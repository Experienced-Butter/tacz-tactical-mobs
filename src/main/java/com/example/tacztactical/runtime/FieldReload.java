package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Per hand, one optional walk and then only physical requests until an observed refill. */
final class FieldReload {
    private static final int WALK_TICKS = 24;
    private Path path;
    private Foot hide;
    private long until, retryAt;
    private Object surveyedHand;

    boolean moving() { return path != null; }
    void replenished() { surveyedHand = null; retryAt = 0; }

    static boolean required(int rounds, int size, boolean window, boolean fireDuty, boolean clear) {
        return size > 0 && rounds >= 0 && (rounds == 0 || window && !fireDuty && !clear && 3L * rounds < size);
    }

    static boolean acceptable(double length, int dy, boolean reachable, boolean safe, boolean free) {
        return length > 0 && length <= 3 && Math.abs(dy) <= 1 && reachable && safe && free;
    }

    static boolean keepWalking(long now, long until, boolean valid, boolean arrived) {
        return valid && !arrived && now < until;
    }

    boolean tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (busy(e, m, p)) {
            cancel(level, e, m, p, now);
            return false;
        }
        if (m.reloadStarted >= 0) {
            GunnerBrain.stop(m, p);
            TeamPhaseDirector.lower(m, p);
            return true;
        }
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!TeamPhaseDirector.ammo(g) || g.reloading() || g.needsBolt()) {
            cancel(level, e, m, p, now);
            if (g != null && g.needsBolt() && !g.bolting()) FireControl.service(level, e, m, p, now, false);
            return g != null && g.reloading();
        }
        // A periodic idle window supplements explicit service(..., true) callers. Never pre-empt a burst.
        if (g.loadedRounds() == 0 && m.peek != null) m.peek.cancel(level, e, m, p, now, "empty", false);
        boolean window = moving() || e.arena && m.burst == 0 && Math.floorMod(now + m.slot, 20) == 0;
        return service(level, e, m, p, now, g, window);
    }

    private static boolean busy(Encounter e, Encounter.Member m, Pillager p) {
        // OPEN has its own physical feed, and emergencies own the actor. A routine order
        // can veto a detour, never an empty magazine's in-place request.
        return m.needsDraw || m.wounded.active() || !p.isAlive() || p.isNoAi()
                || e.paused() || e.waiting() || e.withdrawing() || e.conflict.evacuating(m.id)
                || e.phase.openReloading(m.id);
    }

    boolean service(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                    TaczGunAdapter.State g, boolean window) {
        int rounds = g.loadedRounds();
        boolean assigned = e.phase.busyForReload(m.id) || m.peek != null;
        if (busy(e, m, p) || !TeamPhaseDirector.ammo(g) || m.reloadStarted >= 0
                || !required(rounds, g.capacity(), window && !assigned && m.burst == 0, e.phase.needsFire(m.id), false)
                || rounds > 0 && e.target != null && FireControl.clearShot(level, e, m, p, now)) {
            cancel(level, e, m, p, now);
            return false;
        }
        if (!TeamPhaseDirector.operable(m, g) || g.shootCooldownMs() > 0 || !TaczGunAdapter.unlocked(p)
                || p.isSprinting() || !m.movement.canShoot()) {
            cancel(level, e, m, p, now);
            if (rounds == 0) { GunnerBrain.stop(m, p); TeamPhaseDirector.lower(m, p); }
            return rounds == 0;
        }
        FireControl.observeLoadout(level, e, m, g);
        TeamPhaseDirector.lower(m, p);
        if (moving()) {
            if (!assigned && surveyedHand == p.getMainHandItem() && continuing(level, e, m, p, now)) return true;
            cancel(level, e, m, p, now);
        } else if (surveyedHand != p.getMainHandItem()) {
            surveyedHand = p.getMainHandItem();
            e.shortRange.release(m, p);
            GunnerBrain.stop(m, p);
            if (!assigned && (m.role == com.example.tacztactical.core.Role.SNIPER || e.phase.spareReloadStep(e, now))
                    && begin(level, e, m, p, now)) return true;
        }
        GunnerBrain.stop(m, p);
        if (now >= retryAt) {
            retryAt = now + 5;
            if (FireControl.startReload(level, e, m, p, now, g)) return true;
        }
        return rounds == 0;
    }

    private static List<Point> threats(Encounter e, Encounter.Member m, long now) {
        var threats = new ArrayList<Point>(e.cover.threats);
        if (m.sight != null && now - m.sightAt <= 10) threats.add(CoverCoordinator.point(m.sight));
        else if (e.target != null) {
            var seen = e.cover.observed(e.target, now, 20);
            if (seen != null) threats.add(seen);
        }
        return threats;
    }

    private static Foot foot(BlockPos b) { return new Foot(b.getX(), b.getY(), b.getZ()); }
    static boolean safe(ServerLevel world, Encounter e, Pillager p, CoverField field, BlockPos b, long now) {
        Vec3 at = Vec3.atBottomCenterOf(b);
        var box = p.getBoundingBox().move(at.subtract(p.position()));
        return world.hasChunkAt(b) && field.walkable(foot(b)) && HazardSensor.cool(world, b)
                && world.noCollision(p, box) && world.getEntitiesOfClass(LivingEntity.class, box.inflate(.1),
                    other -> other != p && other.isAlive()).isEmpty()
                && SquadManager.get(world).occupancy.free(e.id, p.getUUID(), null, foot(b), now);
    }

    private static boolean shield(CoverField field, BlockPos feet, List<Point> threats) {
        return !threats.isEmpty() && CoverTactics.assess(field, foot(feet), threats).status() == CoverTactics.Status.SAFE
                && PeekController.protectedAt(field, Vec3.atBottomCenterOf(feet), CoverTactics.Stance.STANDING, threats);
    }

    private boolean begin(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var threats = threats(e, m, now);
        if (threats.isEmpty() || !HazardSensor.cool(level, p.blockPosition())) return false;
        var field = new CoverField(level, SquadManager.get(level).arena.terrain());
        if (PeekController.protectedAt(field, p.position(), CoverTactics.Stance.STANDING, threats)) return false;
        var origin = p.position();
        var options = BlockPos.betweenClosedStream(p.blockPosition().offset(-3, -1, -3), p.blockPosition().offset(3, 1, 3))
                .filter(b -> !b.equals(p.blockPosition()) && origin.distanceToSqr(Vec3.atBottomCenterOf(b)) <= 9)
                .map(BlockPos::immutable).sorted(Comparator.comparingDouble(b -> origin.distanceToSqr(Vec3.atBottomCenterOf(b)))).toList();
        for (var b : options) {
            if (!safe(level, e, p, field, b, now) || !shield(field, b, threats)) continue;
            Path candidate = p.getNavigation().createPath(b, 0);
            if (candidate == null || !candidate.canReach() || candidate.getEndNode() == null
                    || !candidate.getEndNode().asBlockPos().equals(b)) continue;
            Vec3 prev = origin;
            double length = 0;
            boolean valid = true;
            for (int i = 0; i < candidate.getNodeCount(); i++) {
                var node = candidate.getNode(i).asBlockPos();
                if (i == 0 && node.equals(p.blockPosition())) continue;
                if (Math.abs(node.getY() - p.getBlockY()) > 1 || !safe(level, e, p, field, node, now)) { valid = false; break; }
                var next = candidate.getEntityPosAtNode(p, i);
                length += prev.distanceTo(next);
                prev = next;
            }
            if (!acceptable(length, b.getY() - p.getBlockY(), candidate.canReach(), valid,
                    SquadManager.get(level).occupancy.free(e.id, m.id, null, foot(b), now))) continue;
            if (!CoverCoordinator.reserve(level, e, m, "reload:" + b.asLong(), foot(b), now)) continue;
            hide = foot(b);
            path = candidate;
            until = now + WALK_TICKS;
            if (!p.getNavigation().moveTo(path, MovementState.WALK.speedMultiplier())) {
                cancel(level, e, m, p, now);
                return false;
            }
            TacticalTrace.log(level, e, m, "FIELD_RELOAD_WALK", "length", length, "feet", hide, "until", until);
            return true;
        }
        return false;
    }

    private boolean continuing(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var nav = p.getNavigation();
        var end = path.getEndNode();
        if (end == null || nav.getPath() != path || surveyedHand != p.getMainHandItem() || nav.isDone()
                || !SquadManager.get(level).occupancy.owns(e.id, m.id, hide, false, now)) return false;
        var field = new CoverField(level, SquadManager.get(level).arena.terrain());
        var threats = threats(e, m, now);
        var goal = end.asBlockPos();
        if (!foot(goal).equals(hide) || !shield(field, goal, threats) || !HazardSensor.cool(level, p.blockPosition())) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++)
            if (!safe(level, e, p, field, path.getNode(i).asBlockPos(), now)) return false;
        boolean arrived = p.blockPosition().equals(goal)
                && PeekController.protectedAt(field, p.position(), CoverTactics.Stance.STANDING, threats);
        return keepWalking(now, until, true, arrived);
    }

    void cancel(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!moving()) return;
        if (p.getNavigation().getPath() == path) GunnerBrain.stop(m, p);
        if (SquadManager.get(level).occupancy.owns(e.id, m.id, hide, false, now))
            CoverCoordinator.release(level, e, m, false, "reload_walk_end");
        path = null;
        hide = null;
    }
}
