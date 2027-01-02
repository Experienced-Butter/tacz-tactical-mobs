package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Encounter-local advice only. Never grants a route, a trigger, or a team fire receipt. */
final class MachineGunCoordinator {
    record Peer(UUID id, Vec3 feet, boolean servicing, boolean covering) {}
    private record Pulse(UUID focus, long tick) {}
    private final Map<UUID, Pulse> pulses = new HashMap<>();
    // Selection is a soft claim, never a shot, a fire-floor receipt or proof of LOS.
    private final Map<UUID, Pulse> selections = new HashMap<>();
    private final Map<UUID, Long> yielded = new HashMap<>(), deferredSince = new HashMap<>();
    private record Logged(long tick, Object change) {}
    private final Map<String, Map<UUID, Logged>> traces = new HashMap<>();

    static boolean paired(Encounter e, Encounter.Member m) {
        if (m.role != Role.MACHINE_GUNNER || !e.arena || e.rival == null || e.playerMode()
                || m.missingSince >= 0 || m.wounded.active() || e.members.get(m.id) != m) return false;
        for (var other : e.members.values()) {
            if (partner(m.id, other)) return true;
        }
        return false;
    }

    static boolean partner(UUID self, Encounter.Member other) {
        return other.role == Role.MACHINE_GUNNER && !self.equals(other.id) && other.missingSince < 0
                && !other.wounded.active();
    }

    static boolean free(Encounter e, Encounter.Member m) {
        return availableForService(e, m, false);
    }

    // OPEN already blocks its requester before trying the physical reload. Only that
    // very start reservation may participate in a veto; it never makes a shooter free.
    static boolean availableForService(Encounter e, Encounter.Member m, boolean reservedStart) {
        return !e.breaker.owns(m.id) && !m.fieldReload.moving() && m.reloadStarted < 0 && !m.needsDraw
                && (reservedStart || !e.phase.openReloading(m.id)) && !e.phase.rejoining(m.id);
    }

    static List<Peer> peers(ServerLevel level, Encounter e, Encounter.Member m, long now) {
        if (!paired(e, m)) return List.of();
        var peers = new ArrayList<Peer>();
        for (var other : e.members.values()) {
            if (!partner(m.id, other)) continue;
            var p = SquadManager.loaded(level, e, other.id);
            if (p == null || !p.isAlive() || p.isNoAi()) continue;
            var gun = TaczGunAdapter.snapshot(p).orElse(null);
            boolean servicing = other.reloadStarted >= 0 || other.fieldReload.moving()
                    || gun != null && (gun.reloading() || gun.loadedRounds() == 0);
            // A confirmed shot just put this gun on cooldown. Allow that short recovery only
            // for the same focus; a generic lock, a critical casualty or a dry gun is not cover.
            boolean covering = !servicing && free(e, other) && TeamPhaseDirector.operable(other, gun)
                    && gun.loadedRounds() >= 3 && gun.gunId() != null && gun.gunId().toString().equals(other.weapon)
                    && TeamPhaseDirector.fit(p) && !p.isSprinting() && HazardSensor.cool(level, p.blockPosition())
                    && !TeamPhaseDirector.pinned(other, now) && now >= other.hurtUntil && now >= other.relocateUntil
                    && (TeamPhaseDirector.ready(other, p, gun, now) || other.nextShot <= now + 2
                        && gun.shootCooldownMs() <= 100 && e.phase.machineGuns.recent(other.id, e.target, now, 2))
                    && !FireControl.triggerBlocked(e, other, p, false)
                    && e.target != null && FireControl.clearShot(level, e, other, p, now);
            peers.add(new Peer(other.id, p.position(), servicing, covering));
        }
        return peers;
    }

    // Do not trade away the last live lane. Empty magazines always take the real FieldReload path.
    static boolean hold(int rounds, boolean lane, List<Peer> peers) {
        return rounds > 0 && !peers.isEmpty() && peers.stream().noneMatch(Peer::covering)
                && (lane || peers.stream().anyMatch(Peer::servicing));
    }

    // One bounded delay per service, not a sliding deadline. Once expired, a rejected
    // adapter request may retry freely until a real reload starts.
    boolean delayService(UUID id, long now, int rounds, boolean lane, List<Peer> others) {
        if (!hold(rounds, lane, others)) return false;
        long start = deferredSince.computeIfAbsent(id, key -> now);
        return now >= start && now - start < 12;
    }

    void reloadStarted(UUID id) {
        deferredSince.remove(id);
        selections.remove(id);
    }

    boolean deferReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, int rounds) {
        if (rounds <= 0 || !paired(e, m) || !availableForService(e, m,
                e.phase.openReloading(m.id) && e.phase.startReserved(m.id, now)) || !TeamPhaseDirector.fit(p)
                || now < m.hurtUntil || TeamPhaseDirector.pinned(m, now) || !HazardSensor.cool(level, p.blockPosition())) return false;
        var others = peers(level, e, m, now);
        boolean lane = e.target != null && FireControl.clearShot(level, e, m, p, now);
        if (!delayService(m.id, now, rounds, lane, others)) {
            trace(level, e, m, now, "MG_RELOAD_RELEASE", "reason", others.isEmpty() ? "no_peer"
                    : others.stream().anyMatch(Peer::covering) ? "covered" : lane || others.stream().anyMatch(Peer::servicing)
                    ? "deadline" : "no_lane");
            return false;
        }
        if (allowTrace(m.id, now, "MG_RELOAD_COVER", deferredSince.get(m.id)))
            TacticalTrace.log(level, e, m, "MG_RELOAD_COVER", "rounds", rounds, "lane", lane,
                    "servicing", others.stream().anyMatch(Peer::servicing), "until", deferredSince.get(m.id) + 12,
                    "focus", TacticalTrace.code(e.target));
        return true;
    }

    // One request at most per four ticks per slot as before. Queue even during a lease, so
    // equal modulo slots and a long completed leg cannot always favour the first roster entry.
    static final class Turns {
        private final Map<UUID, Long> waiting = new LinkedHashMap<>();
        private long spent = Long.MIN_VALUE, lastDue = Long.MIN_VALUE, swept = Long.MIN_VALUE;

        boolean probe(UUID id, long now, boolean due) {
            // A fully leased/retrying slot is not a missed turn. Preserve its queue for
            // a complete four-tick poll cycle. An absent head which blocked a due request
            // gets no such grace. Sweep once, before any caller changes this tick's state.
            if (swept != now) {
                swept = now;
                waiting.values().removeIf(t -> t > now || now - t > (t == lastDue && t != spent ? 3 : 4));
            }
            waiting.put(id, now);
            if (!due) return false;
            lastDue = now;
            if (spent == now || !waiting.keySet().iterator().next().equals(id)) return false;
            waiting.remove(id); // spend the turn even on a rejected survey
            spent = now;
            return true;
        }
    }

    // Reject a shared cell and either gun standing between the other and the report.
    // Compare horizontal columns only where the nearer gun overlaps the far gun's
    // projected lane in height. The actual 3D lane and occupancy checks remain mandatory.
    static boolean sameCell(Vec3 goal, Vec3 feet) {
        return Math.abs(goal.y - feet.y) < 2 && goal.subtract(feet).horizontalDistance() < 1.5;
    }

    static String conflict(Vec3 goal, Vec3 report, List<Peer> peers) {
        if (Double.isFinite(spacing(goal, report, peers))) return null;
        return peers.stream().anyMatch(peer -> sameCell(goal, peer.feet)) ? "cell" : "column";
    }

    // A moving ally can invalidate a previously safe destination. Checking current
    // positions must not scan enemies, update team sightings or touch gun state.
    static String renewedConflict(ServerLevel level, Encounter e, Encounter.Member m, Vec3 goal, Vec3 report) {
        if (!paired(e, m)) return null;
        for (var other : e.members.values()) {
            if (!partner(m.id, other)) continue;
            var p = SquadManager.loaded(level, e, other.id);
            if (p == null || !p.isAlive() || p.isNoAi()) continue;
            var reason = conflict(goal, report, List.of(new Peer(other.id, p.position(), false, false)));
            if (reason != null) return reason;
        }
        return null;
    }

    static double spacing(Vec3 goal, Vec3 report, List<Peer> peers) {
        double penalty = 0;
        for (var peer : peers) {
            if (sameCell(goal, peer.feet)) return Double.POSITIVE_INFINITY;
            Vec3 a = goal.add(0, 1.6, 0).subtract(report), b = peer.feet.add(0, 1.6, 0).subtract(report);
            Vec3 far = a.horizontalDistanceSqr() >= b.horizontalDistanceSqr() ? a : b;
            Vec3 near = far == a ? b : a;
            double along = (near.x * far.x + near.z * far.z) / Math.max(.000001, far.horizontalDistanceSqr());
            if (along <= 0 || Math.abs(near.y - along * far.y) >= 2) continue;
            double across = near.subtract(far.scale(along)).horizontalDistance();
            if (across < .9) return Double.POSITIVE_INFINITY;
            penalty = Math.max(penalty, 2 * Math.max(0, 4 - across));
        }
        return penalty;
    }

    void fired(UUID id, UUID target, long now) {
        selections.remove(id);
        pulses.put(id, new Pulse(target, now));
    }

    void selected(UUID id, UUID target, long now) {
        if (target == null) selections.remove(id);
        else selections.put(id, new Pulse(target, now));
    }

    boolean claimed(Encounter e, Encounter.Member self, UUID target, long now) {
        for (var peer : e.members.values()) {
            if (!partner(self.id, peer) || !free(e, peer)) continue;
            var pick = selections.get(peer.id);
            if (pick != null && now >= pick.tick && now - pick.tick <= 1) {
                if (pick.focus.equals(target)) return true;
            } else if (recent(peer.id, target, now, 6)) return true;
        }
        return false;
    }

    boolean recent(UUID id, UUID target, long now, int age) {
        var pulse = pulses.get(id);
        return pulse != null && pulse.focus.equals(target) && now >= pulse.tick && now - pulse.tick <= age;
    }

    boolean stagger(UUID id, UUID target, long now, List<Peer> peers) {
        Long last = yielded.get(id);
        if (last != null && now >= last && now - last < 8) return false;
        for (var peer : peers) {
            if (peer.covering && !id.equals(peer.id) && recent(peer.id, target, now, 0)) {
                yielded.put(id, now);
                return true;
            }
        }
        return false;
    }

    // Divide the original +/-1.4 sweep, not the accuracy model, into stable UUID sub-sectors.
    static double sweep(UUID id, double original, List<Peer> peers) {
        int rank = 0, count = 1;
        for (var peer : peers) if (peer.covering && !id.equals(peer.id)) {
            if (peer.id.compareTo(id) < 0) rank++;
            count++;
        }
        return count == 1 ? original : (original + 1.4 + 2.8 * rank) / count - 1.4;
    }

    boolean allowTrace(UUID id, long now, String event, Object change) {
        var perGun = traces.computeIfAbsent(event, ignored -> new HashMap<>());
        var last = perGun.get(id);
        if (last != null && now >= last.tick && now - last.tick < 20
                && java.util.Objects.equals(change, last.change)) return false;
        perGun.put(id, new Logged(now, change));
        return true;
    }

    void trace(ServerLevel level, Encounter e, Encounter.Member m, long now, String event, String key, Object value) {
        if (!allowTrace(m.id, now, event, null)) return;
        TacticalTrace.log(level, e, m, event, key, value, "focus", TacticalTrace.code(e.target));
    }
}
