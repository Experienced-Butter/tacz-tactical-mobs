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
    private final Map<UUID, Long> yielded = new HashMap<>(), deferredSince = new HashMap<>();
    private final Map<String, Map<UUID, Long>> nextTrace = new HashMap<>();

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
        return !e.breaker.owns(m.id) && !m.fieldReload.moving() && m.reloadStarted < 0 && !m.needsDraw
                && !e.phase.openReloading(m.id) && !e.phase.rejoining(m.id);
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

    void reloadStarted(UUID id) { deferredSince.remove(id); }

    boolean deferReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, int rounds) {
        if (rounds <= 0 || !paired(e, m) || !free(e, m) || !TeamPhaseDirector.fit(p)
                || now < m.hurtUntil || TeamPhaseDirector.pinned(m, now) || !HazardSensor.cool(level, p.blockPosition())) return false;
        var others = peers(level, e, m, now);
        if (!delayService(m.id, now, rounds, e.target != null && FireControl.clearShot(level, e, m, p, now), others)) return false;
        trace(level, e, m, now, "MG_RELOAD_COVER", "rounds", rounds);
        return true;
    }

    // One request at most per four ticks per slot as before. Queue even during a lease, so
    // equal modulo slots and a long completed leg cannot always favour the first roster entry.
    static final class Turns {
        private final Map<UUID, Long> waiting = new LinkedHashMap<>();
        private long spent = Long.MIN_VALUE;

        boolean probe(UUID id, long now, boolean due) {
            // Retain a losing request through the next slot even if it only polls every
            // fourth tick. An absent head otherwise expires before the next full cycle.
            // Do not expire a third applicant midway through this tick after the
            // second applicant advanced 'spent' and before the third can refresh.
            if (spent != now) waiting.values().removeIf(t -> t > now || now - t > (t == spent ? 4 : 3));
            waiting.put(id, now);
            if (!due || spent == now || !waiting.keySet().iterator().next().equals(id)) return false;
            waiting.remove(id); // spend the turn even on a rejected survey
            spent = now;
            return true;
        }
    }

    // Reject a shared cell and either gun standing between the other and the report.
    // Compare horizontal columns only where the nearer gun overlaps the far gun's
    // projected lane in height. The actual 3D lane and occupancy checks remain mandatory.
    static double spacing(Vec3 goal, Vec3 report, List<Peer> peers) {
        double penalty = 0;
        for (var peer : peers) {
            if (Math.abs(goal.y - peer.feet.y) < 2 && goal.subtract(peer.feet).horizontalDistance() < 1.5)
                return Double.POSITIVE_INFINITY;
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
        pulses.put(id, new Pulse(target, now));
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

    void trace(ServerLevel level, Encounter e, Encounter.Member m, long now, String event, String key, Object value) {
        var perGun = nextTrace.computeIfAbsent(event, keyName -> new HashMap<>());
        if (now < perGun.getOrDefault(m.id, -1L)) return;
        perGun.put(m.id, now + 20);
        TacticalTrace.log(level, e, m, event, key, value, "focus", TacticalTrace.code(e.target));
    }
}
