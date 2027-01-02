package com.example.tacztactical.runtime;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

/** One clock and at most one short, interruptible navigation lease per arena side. */
final class StalemateBreaker {
    static final int QUIET = 200, RETRY = 40, DISTANCE = 5;
    private static final int MAX_PATH = 9;
    // One circuit of the four long guns in the 5v1 trace, plus a bounded retry margin.
    static final int FRONT_TICKS = 6 * QUIET;
    private record Front(Vec3 report, double radius, long until) {}
    private final Map<UUID, Front> fronts = new HashMap<>();
    private UUID lastWalker, firstChoice;
    private String lastDenial;
    private long logAgain;
    final EndgameSearch search = new EndgameSearch();
    private record Sample(Vec3 anchor, float health, int shots, int quiet) {}
    private long scoutRetry;
    private boolean scoutOnly;
    private String source;
    private int perimeterLeg;
    private final Map<UUID, Sample> samples = new HashMap<>();
    private long previous = -1, retryAt, offeredAt = -1, drivenAt = -1;
    private int idle, attempts;
    private boolean reacted, hadCandidate;
    private UUID owner;
    private CheckedWalk walk;
    private Vec3 report;

    boolean owns(UUID id) { return owner != null && owner.equals(id); }
    int idleTicks() { return idle; }
    void casualty() { reacted = true; }

    // FireControl increments shots only on actual success (including suppression), never on a warning.
    // Keep the anchor until horizontal displacement reaches 1/4 block: slow walks count, jitter doesn't.
    void sample(UUID id, Vec3 at, float health, int shots) {
        var before = samples.get(id);
        boolean moved = before != null && at.subtract(before.anchor).horizontalDistanceSqr() >= .0625;
        boolean combat = before != null && (health < before.health || shots > before.shots);
        if (combat) fronts.remove(id);
        if (moved || combat) reacted = true;
        int quiet = moved || combat ? 0 : before == null ? 1 : Math.min(QUIET, before.quiet + 1);
        samples.put(id, new Sample(before == null || moved ? at : before.anchor, health, shots, quiet));
    }

    boolean resting(UUID id) {
        var sample = samples.get(id);
        return sample != null && sample.quiet >= QUIET;
    }

    boolean due(long now, boolean active) {
        if (now == previous) return false;
        if (!active || now != previous + 1 || reacted) {
            idle = attempts = 0;
            retryAt = 0;
            lastDenial = null;
        }
        previous = now;
        boolean quiet = active && !reacted;
        reacted = false;
        if (!quiet) return false;
        if (idle < Integer.MAX_VALUE) idle++;
        if (owner != null || idle < QUIET || now < retryAt) return false;
        retryAt = now + RETRY;
        attempts++;
        return true;
    }

    static boolean fighting(Encounter e) {
        return e.arena && !e.withdrawn && !e.withdrawing() && !e.paused() && !e.waiting()
                && (e.command == null || e.command.type() != OrderType.WITHDRAW_REAR
                && e.command.type() != OrderType.WITHDRAW_TEAM);
    }

    static Vec3 direction(Encounter e, long now) {
        var seen = SniperPositioner.report(e, now);
        if (seen != null) return seen;
        // A remembered locus is a direction for walking only. Never refresh sight or authorize fire.
        return e.seenAt >= 0 && now >= e.seenAt && now - e.seenAt <= QUIET + 2 * RETRY ? e.lastSeen : null;
    }

    static boolean available(Encounter.Member m, boolean fit, boolean locked, int rounds) {
        return m.role != Role.SNIPER && m.role.defaultWeapon() != WeaponCategory.CLOSE && mobile(m, fit, locked, rounds);
    }

    static boolean mobile(Encounter.Member m, boolean fit, boolean locked, int rounds) {
        return fit && !m.wounded.active() && armed(m, locked, rounds);
    }

    private static boolean armed(Encounter.Member m, boolean locked, int rounds) {
        return !m.needsDraw && m.reloadStarted < 0 && !m.fieldReload.moving() && !locked && rounds > 0;
    }

    // A cold, leaderless roster lacking ordinary walkers is not necessarily immobile.
    // Never press a casualty into service while a healthy teammate remains, even if
    // the latter is reloading. A last stand is not a retreat or a commanded rear post.
    static boolean coldWalker(Encounter e, Encounter.Member m, long now, boolean fit, boolean locked, int rounds,
                              java.util.function.Predicate<Encounter.Member> lastStand, boolean contact) {
        if (!fighting(e) || e.captain != null || m.role == Role.SNIPER || contact || !armed(m, locked, rounds)
                || now < m.nextShot || now < m.hurtUntil || now < e.threatUntil || now < m.relocateUntil
                || m.sight != null && now - m.sightAt <= 10 || !e.breaker.search.cold(e, now)) return false;
        if (fit && (m.wounded.active() || m.role.defaultWeapon() != WeaponCategory.CLOSE)) return false;
        for (var other : e.members.values()) {
            if (!lastStand.test(other) && (!fit || other.role.defaultWeapon() != WeaponCategory.CLOSE)) return false;
        }
        return true;
    }

    private static boolean ready(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!p.isAlive() || p.isNoAi() || p.isOnFire() || p.isInWater() || p.isSprinting()
                || e.conflict.evacuating(m.id) || e.phase.exposing(m.id) || e.phase.openReloading(m.id)) return false;
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        if (!TeamPhaseDirector.operable(m, gun) || !gun.gunId().toString().equals(m.weapon)) return false;
        boolean locked = !TaczGunAdapter.unlocked(p) || gun.needsBolt() || gun.bolting()
                || gun.reloading() || gun.drawCooldownMs() > 0;
        boolean fit = TeamPhaseDirector.fit(p);
        if (m.role == Role.SNIPER) return SniperPositioner.canScout(e, m, fit, locked, gun.loadedRounds());
        if (available(m, fit, locked, gun.loadedRounds())) return true;
        if (e.captain != null || !fit && !m.wounded.lastStand() || e.phase.occupied(m.id)
                || !gun.canFire() || gun.shootCooldownMs() > 0) return false;
        // Wounded defenders can see a shot before a team report exists. This veto is
        // read-only: never copy hidden target coordinates into sight, lead or receipts.
        var target = CombatTarget.resolve(level, e);
        boolean contact = target != null && Perception.visible(level, e, p, target, FireControl.range(m.role, e.environment))
                && Perception.inView(p.getViewVector(1), target.getEyePosition().subtract(p.getEyePosition()));
        return coldWalker(e, m, now, fit, locked, gun.loadedRounds(), other -> other.wounded.lastStand(), contact);
    }

    record Goal(int x, int z, double distance, double forward) {}

    /** Rank real block centers in a forward cone, not path length or the number of navigation calls. */
    static List<Goal> goals(Vec3 from, Vec3 target) {
        return goals(from, target, DISTANCE + .5);
    }

    private static List<Goal> goals(Vec3 from, Vec3 target, double limit) {
        if (target == null) return List.of();
        var delta = target.subtract(from).multiply(1, 0, 1);
        if (delta.lengthSqr() < 1) return List.of();
        var axis = delta.normalize();
        var origin = BlockPos.containing(from);
        var goals = new ArrayList<Goal>();
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            if (dx == 0 && dz == 0) continue;
            int x = origin.getX() + dx, z = origin.getZ() + dz;
            var step = new Vec3(x + .5 - from.x, 0, z + .5 - from.z);
            double distance = step.length(), forward = step.dot(axis);
            if (distance > limit || forward < .8 * distance || forward > delta.length()
                    || delta.subtract(step).lengthSqr() < 4) continue;
            goals.add(new Goal(x, z, distance, forward));
        }
        goals.sort(Comparator.comparingDouble((Goal g) -> Math.abs(DISTANCE - g.distance) + g.distance - g.forward)
                .thenComparing(Comparator.comparingDouble(Goal::forward).reversed()));
        return goals;
    }

    // Vanilla stops inside the destination cell, not at its exact center. Give CheckedWalk
    // its arrival radius, then fall back to the farthest safe center if terrain is tight.
    static List<Goal> landings(Vec3 from, Vec3 target) {
        var choices = new ArrayList<>(goals(from, target, DISTANCE + 1.5));
        double full = DISTANCE + CheckedWalk.ARRIVAL_RADIUS;
        choices.sort(Comparator.comparingInt((Goal g) -> g.distance >= full ? 0 : 1)
                .thenComparingDouble(g -> g.distance >= full ? g.distance - full + 2 * (g.distance - g.forward) : -g.distance)
                .thenComparing(Comparator.comparingDouble(Goal::forward).reversed()));
        return choices;
    }

    // Only a measured, forward arrival can constrain *optional* cover correction. This is
    // neither an order nor a reservation: no navigation, fire authorization or clock reset.
    String arrived(UUID id, Vec3 from, Vec3 at, Vec3 target, long now) {
        double radius = at.subtract(target).horizontalDistance();
        if (from.subtract(target).horizontalDistance() - radius < .25) return "no_forward_gain";
        fronts.put(id, new Front(target, radius, now + FRONT_TICKS));
        return at.subtract(from).horizontalDistance() >= DISTANCE ? "arrived" : "short_safe_endpoint";
    }

    // Reload and danger can bypass cover recovery entirely. Observe them even on ticks
    // with no refuge candidates so that an old front cannot revive afterwards.
    void expireFront(Encounter e, Encounter.Member m, Vec3 eye, long now) {
        var front = fronts.get(m.id);
        if (front == null) return;
        if (now >= front.until || !fighting(e) || m.wounded.active() || m.reloadStarted >= 0
                || m.fieldReload.moving() || m.needsDraw || now < e.threatUntil
                || (eye != null && eye.subtract(front.report).horizontalDistanceSqr() > 64)) {
            fronts.remove(m.id);
        }
    }

    boolean permitsRefuge(Encounter e, Encounter.Member m, Vec3 eye, Vec3 goal, long now) {
        expireFront(e, m, eye, now);
        var front = fronts.get(m.id);
        // A fixed radius, never the previous refuge: repeated small returns cannot ratchet back.
        return front == null || goal.subtract(front.report).horizontalDistance() <= front.radius + .2;
    }

    // SquadManager visits insertion order. Start after the last walker on the first offer;
    // wrap to normal order if none follow, and never restrict a retry after a route failure.
    static UUID nextChoice(Encounter e, UUID last, int attempt, java.util.function.Predicate<Encounter.Member> ready) {
        if (attempt != 1 || last == null) return null;
        boolean after = false;
        for (var member : e.members.values()) {
            if (after && ready.test(member)) return member.id;
            if (member.id.equals(last)) after = true;
        }
        return null;
    }

    void reset(ServerLevel level, Encounter e, long now) {
        if (owner != null) finish(level, e, now, "inactive");
        search.reset();
        perimeterLeg = 0;
        scoutRetry = 0;
        scoutOnly = false;
        samples.clear();
        fronts.clear();
        lastWalker = firstChoice = null;
        lastDenial = null;
        idle = attempts = 0;
        previous = offeredAt = -1;
        retryAt = 0;
        reacted = false;
    }

    void update(ServerLevel level, Encounter e, long now) {
        var manager = SquadManager.get(level);
        var rival = manager.squads.get(e.rival);
        if (!fighting(e) || !manager.arena.fighting() || !EndgameSearch.opponent(e, rival)) {
            reset(level, e, now);
            return;
        }
        if (now != previous + 1) samples.clear();
        search.observe(e, now);
        if (owner != null && (drivenAt < now - 1 || !e.members.containsKey(owner)
                || SquadManager.loaded(level, e, owner) == null || e.members.get(owner).needsDraw))
            finish(level, e, now, "unavailable");
        if (offeredAt >= 0 && offeredAt < now) {
            if (!scoutOnly) rejected(level, e, hadCandidate ? "no_safe_route" : "no_eligible_gunner");
            offeredAt = -1;
        }
        samples.keySet().retainAll(e.members.keySet());
        fronts.keySet().retainAll(e.members.keySet());
        var point = direction(e, now);
        boolean alive = false, scout = false;
        for (var member : e.members.values()) {
            var actor = SquadManager.loaded(level, e, member.id);
            if (actor == null || !actor.isAlive()) { samples.remove(member.id); fronts.remove(member.id); continue; }
            alive = true;
            sample(member.id, actor.position(), actor.getHealth(), member.shots);
            if (member.role == Role.SNIPER && resting(member.id) && TeamPhaseDirector.fit(actor)) scout = true;
            expireFront(e, member, point, now);
        }
        boolean teamDue = due(now, alive);
        // A moving searcher legitimately resets the *team* clock. It must not keep a stationary
        // sniper at a blind perch indefinitely. Give one independent scout a checked walk instead.
        if (!teamDue && !(scout && owner == null && idle == 0 && now >= scoutRetry && search.cold(e, now))) return;
        scoutOnly = !teamDue;
        if (scoutOnly) scoutRetry = now + RETRY;
        var lead = search.lead(e, rival, now);
        report = lead == null ? null : lead.point();
        source = lead == null ? "NONE" : lead.source();
        if (report == null) { rejected(level, e, "no_direction"); return; }
        offeredAt = now;
        hadCandidate = false;
        firstChoice = choose(e, lastWalker, attempts, scoutOnly, m -> {
            var p = SquadManager.loaded(level, e, m.id);
            return (!scoutOnly || resting(m.id)) && p != null && p.onGround() && ready(level, e, m, p, now)
                    && HazardSensor.cool(level, p.blockPosition());
        });
    }

    static UUID choose(Encounter e, UUID last, int attempt, boolean scoutOnly,
                       java.util.function.Predicate<Encounter.Member> ready) {
        // First try the original rotation. After a failed offer let a specialist try first on
        // alternate retries, even when roster order puts every sniper before the blocked rifle.
        boolean specialist = scoutOnly || attempt % 2 == 0;
        for (int pass = 0; pass < (scoutOnly ? 1 : 2); pass++, specialist = !specialist) {
            boolean sniper = specialist;
            java.util.function.Predicate<Encounter.Member> eligible = m -> (m.role == Role.SNIPER) == sniper && ready.test(m);
            UUID next = nextChoice(e, last, 1, eligible);
            if (next != null) return next;
            for (var m : e.members.values()) if (eligible.test(m)) return m.id;
        }
        return null;
    }

    boolean logDenial(String reason, long now) {
        if (reason.equals(lastDenial) && now < logAgain) return false;
        lastDenial = reason;
        logAgain = now + 2 * QUIET;
        return true;
    }

    private void rejected(ServerLevel level, Encounter e, String reason) {
        if (!logDenial(reason, previous)) return;
        TacticalTrace.log(level, e, null, "STALEMATE_BREAKER", "team", e.id, "idleTicks", idle,
                "attempt", attempts, "target", report, "source", source, "reason", reason, "retryAt", retryAt);
    }

    // Called after hazard, wounded and physical evacuation handling. An ineligible member simply
    // falls through (in particular to FieldReload); later members can take the same tick's offer.
    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (m.role == Role.SNIPER || scoutOnly) return false;
        return drive(level, e, m, p, now, null);
    }

    CheckedWalk scoutWalk(UUID id) { return owns(id) ? walk : null; }

    boolean offered(UUID id, long now) {
        return owns(id) || offeredAt == now && owner == null && !reacted && (firstChoice == null || firstChoice.equals(id));
    }

    boolean drive(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, SniperCoordinator peers) {
        boolean sniper = peers != null;
        if (sniper != (m.role == Role.SNIPER) || scoutOnly && !owns(m.id) && !resting(m.id)) return false;
        int clearance = sniper ? 8 : 2;
        if (!owns(m.id) && (offeredAt != now || owner != null || reacted)) return false;
        if (!owns(m.id) && firstChoice != null && !firstChoice.equals(m.id)) return false;
        firstChoice = null; // If this member cannot take it, later members may try in this same tick.
        if (!fighting(e) || !ready(level, e, m, p, now)) {
            interrupt(level, e, m, p, now, "unfit_or_locked");
            return false;
        }
        var field = new CoverField(level, SquadManager.get(level).arena.terrain());
        if (owns(m.id)) {
            if (walk.arrived(p)) {
                if (!CheckedWalk.safe(level, e, p, field, walk.goal(), now, clearance)) {
                    finish(level, e, now, "unsafe_arrival");
                    return false;
                }
                finish(level, e, now, arrived(m.id, walk.start(), p.position(), report, now));
                return true;
            }
            if (!walk.owns(p) || !walk.valid(level, e, p, field, now, clearance, MAX_PATH)
                    || !reserve(level, e, m, walk, now)) {
                finish(level, e, now, "interrupted_or_unsafe");
                return false;
            }
            drivenAt = now;
            if (m.wounded.lastStand() || m.role.defaultWeapon() == WeaponCategory.CLOSE)
                p.getLookControl().setLookAt(report.x, report.y + 1.5, report.z, 30F, 25F);
            return true;
        }
        if (!p.onGround() || !HazardSensor.cool(level, p.blockPosition())) return false;
        hadCandidate = true;
        var approach = EndgameSearch.approach(e.anchor, p.position(), new EndgameSearch.Lead(report, source),
                m.slot, perimeterLeg + Math.max(0, attempts - 1));
        for (var g : landings(p.position(), approach.point())) {
            var goal = CheckedWalk.ground(level, e, g.x, g.z);
            if (goal == null) continue;
            var feet = Vec3.atBottomCenterOf(goal);
            if (sniper && (peers.conflicts(feet, approach.point(), p.getEyeHeight())
                    || source.equals("REPORT") && feet.subtract(report).horizontalDistanceSqr() < 100)) continue;
            var route = CheckedWalk.find(level, e, p, field, goal, now, clearance, MAX_PATH);
            if (route == null) continue;
            if (!sniper) {
                if (m.peek != null) m.peek.cancel(level, e, m, p, now, "forced_advance", false);
                if (!e.soloCaptain) e.phase.yieldToAdvance(level, e, m, p, now);
                e.shortRange.release(m, p);
            }
            OpenProne.release(p);
            CoverCoordinator.release(level, e, m, false, "forced_advance");
            if (!reserve(level, e, m, route, now)) return false;
            if (!route.begin(m, p)) {
                route.stop(m, p);
                CoverCoordinator.release(level, e, m, false, "advance_rejected");
                return false;
            }
            m.advancePermit = false;
            m.aimSince = -1;
            m.burst = 0;
            owner = m.id;
            report = approach.point();
            source = approach.source();
            if (source.equals("PERIMETER")) perimeterLeg++;
            lastWalker = owner;
            lastDenial = null;
            walk = route;
            drivenAt = now;
            offeredAt = -1;
            if (sniper) scoutRetry = now + QUIET;
            TacticalTrace.log(level, e, m, scoutOnly ? "ENDGAME_SCOUT" : "STALEMATE_BREAKER", "team", e.id,
                    "idleTicks", idle, "source", source, "channel", sniper ? "SNIPER" : m.wounded.lastStand()
                            ? "LAST_STAND" : m.role.defaultWeapon() == WeaponCategory.CLOSE ? "CLOSE_SEARCH" : "TEAM",
                    "attempt", attempts, "target", report, "from", route.start(), "goal", goal,
                    "role", m.role, "requested", DISTANCE, "planned", g.distance, "reason", "started");
            // Keep the pending clock until displacement is observed. A failed launch retries in 40t.
            return true;
        }
        return false;
    }

    private static boolean reserve(ServerLevel level, Encounter e, Encounter.Member m, CheckedWalk route, long now) {
        return CoverCoordinator.reserve(level, e, m, "advance:" + route.goal().asLong(), CheckedWalk.foot(route.goal()), now);
    }

    void interrupt(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String reason) {
        fronts.remove(m.id);
        if (owns(m.id)) finish(level, e, now, reason);
    }

    private void finish(ServerLevel level, Encounter e, long now, String reason) {
        var m = e.members.get(owner);
        var actor = m == null ? null : SquadManager.loaded(level, e, owner);
        var at = actor == null ? null : actor.position();
        if (actor != null) walk.stop(m, actor);
        if (m != null) {
            CoverCoordinator.release(level, e, m, false, "advance_end");
            m.nextMove = now;
        }
        TacticalTrace.log(level, e, m, "FORCED_ADVANCE", "team", e.id, "member", owner, "target", report,
                "source", source, "scoutOnly", scoutOnly,
                "from", walk.start(), "goal", walk.goal(), "requested", DISTANCE, "at", at,
                "achieved", at == null ? null : at.subtract(walk.start()).horizontalDistance(), "reason", reason);
        if (idle >= QUIET) retryAt = now + RETRY;
        walk = null;
        owner = null;
    }
}
