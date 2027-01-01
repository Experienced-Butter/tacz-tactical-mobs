package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** A local indication is permission to look, never permission to shoot. No live target is retained. */
final class RearAmbush {
    static final int RANGE = ThreatPriority.EXIT;
    // Do not expand the radius of shared clues, side steps or the old unpressured patrol.
    private static final int LOCAL = 16;
    record Cue(UUID enemy, Vec3 point, long tick, boolean visual) {
        boolean near(Vec3 eye, long now) {
            return tick >= 0 && now >= tick && now - tick <= (visual ? 24 : 10)
                    && eye.distanceToSqr(point) <= LOCAL * LOCAL;
        }
    }

    /** One additional responder per squad. A direct victim does not need to borrow that slot. */
    static final class Board {
        Cue report;
        private UUID responder;
        private long until;

        boolean available(UUID id, long now) { return now >= until || id.equals(responder); }
        void reserve(UUID id, long now) { responder = id; until = now + 6; }
    }

    private Cue impact, contact;
    private CloseThreat.Lock priority;
    private long nextStep, endStep, lastLook = -1, checkSince, retryAfter;
    private Path leg;
    private Vec3 origin;

    static boolean eligible(Role role, boolean free, boolean fit, boolean ready, int rounds,
                            boolean reloading, boolean running, boolean danger) {
        return (role == Role.MACHINE_GUNNER || role == Role.RIFLEMAN || role == Role.CAPTAIN)
                && free && fit && ready && rounds > 0 && !reloading && !running && !danger;
    }

    void hit(Board board, UUID enemy, Vec3 bearing, Vec3 seen, boolean nearLos, long now) {
        impact = new Cue(enemy, seen == null ? bearing : seen, now, seen != null);
        retryAfter = 0;
        // Only a victim with an actual nearby LOS can alert another gun. Outside the cone
        // even this report is just a quantised impact direction, not a target position.
        if (nearLos) board.report = impact;
    }

    static Cue choose(Vec3 eye, long now, Cue impact, Cue contact, Cue report, boolean freeSlot) {
        boolean hit = impact != null && impact.near(eye, now);
        if (contact != null && contact.near(eye, now) && (freeSlot || victim(eye, now, impact, contact))
                && (!hit || contact.enemy.equals(impact.enemy) && contact.tick >= impact.tick)) return contact;
        if (hit) return impact;
        return freeSlot && report != null && report.near(eye, now) ? report : null;
    }

    // The short turn hint must not expire halfway through a real 14-18 tick ADS acquisition.
    // Only current visual evidence of the same assailant can keep the victim's priority.
    static boolean victim(Vec3 eye, long now, Cue impact, Cue contact) {
        return impact != null && (impact.near(eye, now) || impact.tick >= 0 && now >= impact.tick
                && now - impact.tick < 40 && contact != null && contact.visual && contact.near(eye, now)
                && contact.enemy.equals(impact.enemy) && contact.tick >= impact.tick);
    }

    /** Probe lateral, same-height cells only. A report must have a clear line from the new
     * position, and the route must be short and safe. Neither test grants an actual sight. */
    static Vec3 step(Vec3 feet, Cue cue, long now, Predicate<Vec3> lane, Predicate<Vec3> route) {
        if (cue == null || !cue.visual || !cue.near(feet, now)) return null;
        Vec3 d = cue.point.subtract(feet).multiply(1, 0, 1);
        if (d.lengthSqr() < 16) return null;
        Vec3 side = new Vec3(-d.z, 0, d.x).normalize();
        for (int offset : new int[] {1, -1, 2, -2}) {
            Vec3 goal = Vec3.atBottomCenterOf(BlockPos.containing(feet.add(side.scale(offset))));
            if (goal.distanceToSqr(feet) <= 6.25 && goal.distanceToSqr(feet) >= .49
                    && goal.distanceTo(cue.point) >= feet.distanceTo(cue.point) - .5
                    && lane.test(goal) && route.test(goal)) return goal;
        }
        return null;
    }

    private static boolean safe(ServerLevel level, Pillager p, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && HazardSensor.cool(level, pos) && level.getFluidState(pos).isEmpty()
                && level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below())
                && level.noCollision(p, p.getBoundingBox().move(Vec3.atBottomCenterOf(pos).subtract(p.position())));
    }

    private boolean start(ServerLevel level, Pillager p, Vec3 goal) {
        BlockPos end = BlockPos.containing(goal);
        if (!safe(level, p, end)) return false;
        Path path = p.getNavigation().createPath(end, 0);
        if (path == null || !path.canReach() || path.getNodeCount() > 4 || path.getNodeCount() < 1
                || !path.getNodePos(path.getNodeCount() - 1).equals(end)) return false;
        for (int i = 0; i < path.getNodeCount(); i++) {
            BlockPos pos = path.getNodePos(i);
            if (pos.getY() != p.blockPosition().getY() || p.position().distanceToSqr(Vec3.atBottomCenterOf(pos)) > 6.25
                    || !safe(level, p, pos)) return false;
        }
        if (!p.getNavigation().moveTo(path, 1.0)) return false;
        leg = path;
        origin = p.position();
        return true;
    }

    void cancel(Pillager p) {
        if (leg != null && leg == p.getNavigation().getPath()) p.getNavigation().stop();
        leg = null;
    }

    private static boolean see(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, LivingEntity enemy, int radius) {
        double envelope = Perception.scanRange(true, m.role, false);
        return Perception.visible(level, e, p, enemy, Math.min(radius, FireControl.range(m.role, e.environment)))
                && Perception.inView(p.getViewVector(1F), enemy.getEyePosition().subtract(p.getEyePosition()))
                && p.distanceToSqr(enemy) <= envelope * envelope * Perception.visibility(level, enemy);
    }

    boolean owns(UUID target, UUID focus, long now) {
        return priority != null && priority.matches(target, focus, now);
    }

    boolean tracking(UUID focus, long now) {
        return priority != null && owns(priority.enemy(), focus, now - 1);
    }

    // A bearing is useful for ten ticks. Longer victim priority requires uninterrupted sight
    // of that very attacker, not another enemy near the bearing.
    boolean victimOf(UUID target, UUID focus, long now) {
        return impact != null && impact.enemy.equals(target) && impact.tick >= 0 && now >= impact.tick
                && (now - impact.tick <= 10 || now - impact.tick < 40 && owns(target, focus, now - 1));
    }

    /** Private, stationary response. No publication to Board.report, movement or focus change. */
    boolean intercept(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                      Board board, boolean ready) {
        boolean tracking = tracking(e.target, now);
        boolean scan = ready && Math.floorMod(now + m.slot, 4) == 0 && board.available(m.id, now);
        boolean hit = ready && impact != null && !impact.enemy.equals(e.target) && victimOf(impact.enemy, e.target, now);
        if (!tracking && !scan && !hit) return false;
        int range = FireControl.range(m.role, e.environment);
        var focus = PersonalThreat.original(level, e, p, now, range);
        LivingEntity best = null;
        Vec3 point = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (var enemy : CombatTarget.candidates(level, e)) {
            UUID id = enemy.getUUID();
            boolean held = tracking && priority.enemy().equals(id);
            boolean victim = victimOf(id, e.target, now);
            if (id.equals(e.target) || !held && !scan && !(hit && victim)
                    || !victim && !board.available(m.id, now) || !see(level, e, m, p, enemy, RANGE)) continue;
            double distance = p.distanceTo(enemy);
            double score = distance - (held ? 3 : 0);
            if (score >= bestScore) continue;
            var lane = FireControl.visiblePoint(level, e, p, enemy.getBoundingBox(), range, null);
            var sample = new ThreatPriority.Contact(id, new ThreatPriority.Sample(distance, now), null, lane != null);
            if (!CloseThreat.outranks(now, range, focus, sample)) continue;
            best = enemy;
            point = lane;
            bestScore = score;
        }
        if (best == null) {
            // Do not track the unseen attacker's position. Only the frozen impact cue can turn us.
            if (!hit || now - impact.tick > 10 || impact.point.distanceToSqr(p.getEyePosition()) > RANGE * RANGE
                    || focus != null && focus.fresh(now) && focus.distance() <= RANGE) return false;
            m.defence.aimSince = m.aimSince = -1;
            p.getLookControl().setLookAt(impact.point.x, impact.point.y, impact.point.z, 30, 25);
            if (lastLook != now - 1) TacticalTrace.log(level, e, m, "REAR_CHECK", "visual", impact.visual, "victim", true);
            lastLook = now;
            return true;
        }
        UUID id = best.getUUID();
        boolean victim = victimOf(id, e.target, now);
        if (!victim) board.reserve(m.id, now);
        if (!owns(id, e.target, now - 1)) TacticalTrace.log(level, e, m, "CLOSE_THREAT",
                "alternate", TacticalTrace.code(id), "distance", p.distanceTo(best), "victim", victim,
                "focus", TacticalTrace.code(e.target), "focusDistance", focus == null ? null : focus.distance(),
                "pinned", TeamPhaseDirector.pinned(m, now), "pressure", now < e.threatUntil);
        priority = new CloseThreat.Lock(id, e.target, now);
        var sight = m.defence.closeSight(best, point, Perception.visibility(level, best), now);
        return e.phase.engagePersonal(level, e, m, p, now, sight, ready, false);
    }

    /** An owned path cannot outlive its evidence, its time budget or a change of duty. */
    boolean run(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, Board board) {
        boolean victim = victim(p.getEyePosition(), now, impact, contact);
        boolean freeSlot = board.available(m.id, now);
        Cue cue = choose(p.getEyePosition(), now, impact, contact, board.report, freeSlot);
        if (leg != null) {
            if (cue != null && leg == p.getNavigation().getPath() && !p.getNavigation().isDone()
                    && now < endStep && p.position().distanceToSqr(origin) <= 6.25
                    && !leg.isDone() && safe(level, p, leg.getNextNodePos())) {
                if (!victim) board.reserve(m.id, now);
                p.getLookControl().setLookAt(cue.point.x, cue.point.y, cue.point.z, 30, 25);
                return true;
            }
            cancel(p);
        }
        if (now < retryAfter || !p.getNavigation().isDone() || !freeSlot && !victim) return false;
        Vec3 eye = p.getEyePosition();
        if (cue == null && Math.floorMod(now + m.slot, 4) == 0) {
            var report = e.cover.observed(e.target, now, 16);
            if (report != null) {
                var primary = new Cue(e.target, new Vec3(report.x(), report.y(), report.z()), e.cover.visualTick(e.target), true);
                if (primary.near(eye, now)) cue = primary;
            }
            for (var other : level.getEntitiesOfClass(Pillager.class, p.getBoundingBox().inflate(LOCAL))) {
                if (other == p || other.getUUID().equals(e.target) || !see(level, e, m, p, other, LOCAL)) continue;
                if (cue == null || eye.distanceToSqr(other.getEyePosition()) < eye.distanceToSqr(cue.point))
                    cue = new Cue(other.getUUID(), other.getEyePosition(), now, true);
            }
        }
        if (cue == null) return false;
        LivingEntity enemy = level.getEntity(cue.enemy) instanceof LivingEntity other && see(level, e, m, p, other, LOCAL) ? other : null;
        if (enemy != null) {
            contact = new Cue(enemy.getUUID(), enemy.getEyePosition(), now, true);
            board.report = cue = contact;
            Vec3 point = FireControl.visiblePoint(level, e, p, enemy.getBoundingBox(), FireControl.range(m.role, e.environment), null);
            // The original focus already has a normal firing pipeline; don't restart its aim.
            if (point != null && enemy.getUUID().equals(e.target)) return false;
            if (point != null) {
                if (!victim) board.reserve(m.id, now);
                var sight = m.defence.closeSight(enemy, point, Perception.visibility(level, enemy), now);
                return e.phase.engagePersonal(level, e, m, p, now, sight, true, false);
            }
        }
        // Keep a visual report through a turn/leg, but never refresh its timestamp on hearsay.
        if (cue.visual) contact = cue;
        if (lastLook != now - 1) {
            checkSince = now;
            TacticalTrace.log(level, e, m, "REAR_CHECK", "visual", cue.visual, "pos", p.position());
        } else if (now - checkSince >= 12) {
            retryAfter = now + 12;
            return false;
        }
        if (!victim) board.reserve(m.id, now);
        lastLook = now;
        m.aimSince = m.defence.aimSince = -1;
        GunnerBrain.stance(m, p, false, false);
        p.getLookControl().setLookAt(cue.point.x, cue.point.y, cue.point.z, 30, 25);
        if (cue.visual && now >= nextStep && !m.prone && p.onGround() && Perception.inView(p.getViewVector(1F), cue.point.subtract(eye))) {
            nextStep = now + 8;
            Vec3 point = cue.point;
            var goal = step(p.position(), cue, now, feet -> {
                Vec3 from = feet.add(0, p.getEyeHeight(), 0);
                return Perception.loadedBetween(level, from, point) && FireControl.laneFrom(level, e, p, from, point);
            }, feet -> start(level, p, feet));
            if (goal != null) {
                endStep = now + 14;
                nextStep = now + 40;
                GunnerBrain.movement(m, p, MovementState.WALK);
                TacticalTrace.log(level, e, m, "REAR_STEP", "pos", p.position(), "goal", goal);
            }
        }
        return true;
    }
}
