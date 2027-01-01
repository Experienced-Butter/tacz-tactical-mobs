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
    private record Sample(Vec3 anchor, float health, int shots) {}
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
        if (before != null && (moved || health < before.health || shots > before.shots)) reacted = true;
        samples.put(id, new Sample(before == null || moved ? at : before.anchor, health, shots));
    }

    boolean due(long now, boolean active) {
        if (now == previous) return false;
        if (!active || now != previous + 1 || reacted) {
            idle = attempts = 0;
            retryAt = 0;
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
        return m.role != Role.SNIPER && m.role.defaultWeapon() != WeaponCategory.CLOSE
                && fit && !m.wounded.active() && !m.needsDraw && m.reloadStarted < 0
                && !m.fieldReload.moving() && !locked && rounds > 0;
    }

    private static boolean ready(Encounter e, Encounter.Member m, Pillager p) {
        if (!p.isAlive() || p.isNoAi() || p.isOnFire() || p.isInWater() || p.isSprinting()
                || e.conflict.evacuating(m.id) || e.phase.exposing(m.id) || e.phase.openReloading(m.id)) return false;
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        return TeamPhaseDirector.operable(m, gun) && gun.gunId().toString().equals(m.weapon)
                && available(m, TeamPhaseDirector.fit(p), !TaczGunAdapter.unlocked(p) || gun.needsBolt()
                || gun.bolting() || gun.reloading() || gun.drawCooldownMs() > 0, gun.loadedRounds());
    }

    record Goal(int x, int z, double distance, double forward) {}

    /** Rank real block centers in a forward cone, not path length or the number of navigation calls. */
    static List<Goal> goals(Vec3 from, Vec3 target) {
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
            if (distance > DISTANCE + .5 || forward < .8 * distance || forward > delta.length()
                    || delta.subtract(step).lengthSqr() < 4) continue;
            goals.add(new Goal(x, z, distance, forward));
        }
        goals.sort(Comparator.comparingDouble((Goal g) -> Math.abs(DISTANCE - g.distance) + g.distance - g.forward)
                .thenComparing(Comparator.comparingDouble(Goal::forward).reversed()));
        return goals;
    }

    void reset(ServerLevel level, Encounter e, long now) {
        if (owner != null) finish(level, e, now, "inactive");
        samples.clear();
        idle = attempts = 0;
        previous = offeredAt = -1;
        retryAt = 0;
        reacted = false;
    }

    void update(ServerLevel level, Encounter e, long now) {
        if (!fighting(e)) { reset(level, e, now); return; }
        if (owner != null && (drivenAt < now - 1 || !e.members.containsKey(owner)
                || SquadManager.loaded(level, e, owner) == null || e.members.get(owner).needsDraw))
            finish(level, e, now, "unavailable");
        if (offeredAt >= 0 && offeredAt < now) {
            rejected(level, e, hadCandidate ? "no_safe_route" : "no_eligible_gunner");
            offeredAt = -1;
        }
        samples.keySet().retainAll(e.members.keySet());
        boolean alive = false;
        for (var member : e.members.values()) {
            var actor = SquadManager.loaded(level, e, member.id);
            if (actor == null || !actor.isAlive()) { samples.remove(member.id); continue; }
            alive = true;
            sample(member.id, actor.position(), actor.getHealth(), member.shots);
        }
        var point = direction(e, now);
        if (!due(now, alive && (point != null || e.target != null && e.engagedSince >= 0))) return;
        report = point;
        if (report == null) { rejected(level, e, "no_direction"); return; }
        offeredAt = now;
        hadCandidate = false;
    }

    private void rejected(ServerLevel level, Encounter e, String reason) {
        TacticalTrace.log(level, e, null, "STALEMATE_BREAKER", "team", e.id, "idleTicks", idle,
                "attempt", attempts, "target", report, "reason", reason, "retryAt", retryAt);
    }

    // Called after hazard, wounded and physical evacuation handling. An ineligible member simply
    // falls through (in particular to FieldReload); later members can take the same tick's offer.
    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!owns(m.id) && (offeredAt != now || owner != null || reacted)) return false;
        if (!fighting(e) || !ready(e, m, p)) {
            interrupt(level, e, m, p, now, "unfit_or_locked");
            return false;
        }
        var field = new CoverField(level, SquadManager.get(level).arena.terrain());
        if (owns(m.id)) {
            if (walk.arrived(p)) { finish(level, e, now, "arrived"); return true; }
            if (!walk.owns(p) || !walk.valid(level, e, p, field, now, 2, MAX_PATH)
                    || !reserve(level, e, m, walk, now)) {
                finish(level, e, now, "interrupted_or_unsafe");
                return false;
            }
            drivenAt = now;
            return true;
        }
        if (!p.onGround() || !HazardSensor.cool(level, p.blockPosition())) return false;
        hadCandidate = true;
        for (var g : goals(p.position(), report)) {
            var goal = CheckedWalk.ground(level, e, g.x, g.z);
            if (goal == null) continue;
            var route = CheckedWalk.find(level, e, p, field, goal, now, 2, MAX_PATH);
            if (route == null) continue;
            if (m.peek != null) m.peek.cancel(level, e, m, p, now, "forced_advance", false);
            if (!e.soloCaptain) e.phase.yieldToAdvance(level, e, m, p, now);
            e.shortRange.release(m, p);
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
            walk = route;
            drivenAt = now;
            offeredAt = -1;
            TacticalTrace.log(level, e, m, "STALEMATE_BREAKER", "team", e.id, "idleTicks", idle,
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
                "from", walk.start(), "goal", walk.goal(), "requested", DISTANCE, "at", at,
                "achieved", at == null ? null : at.subtract(walk.start()).horizontalDistance(), "reason", reason);
        if (idle >= QUIET) retryAt = now + RETRY;
        walk = null;
        owner = null;
    }
}
