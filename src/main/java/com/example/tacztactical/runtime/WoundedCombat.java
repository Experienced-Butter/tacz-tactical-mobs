package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.WoundedPolicy;
import com.example.tacztactical.core.WoundedPolicy.Mode;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.UUID;

/** Per-member, server-only ownership. No acoustic clue, hidden position or team lease authorises a shot. */
final class WoundedCombat {
    private Mode mode = Mode.NORMAL;
    private UUID issuer, focus;
    private final Bearing bearing = new Bearing();
    private Vec3 goal;
    private Path route;
    private long started, progress, settled;
    private double best;

    static boolean critical(Pillager p) {
        return WoundedPolicy.critical(p.isAlive(), SquadTactics.health(p));
    }

    boolean active() { return mode != Mode.NORMAL; }
    boolean lastStand() { return mode == Mode.LAST_STAND; }
    boolean rear() { return mode == Mode.REAR_SUPPRESS || mode == Mode.STRANDED; }
    boolean defending() { return rear() || mode == Mode.LAST_STAND; }

    /** A disconnected defender keeps only what it actually saw or received before losing command. */
    static final class Bearing {
        private UUID target;
        private Vec3 point;
        private long seen = -1;

        Vec3 update(UUID current, long now, Vec3 visible, Vec3 received, long reported) {
            if (!Objects.equals(current, target) || !WoundedPolicy.report(now, seen)) {
                target = current;
                seen = -1;
                point = null;
            }
            if (current == null) return null;
            if (visible != null) {
                point = visible;
                seen = now;
            } else if (received != null && reported > seen && WoundedPolicy.report(now, reported)) {
                point = received;
                seen = reported; // reading a report is not a new observation
            }
            return point;
        }
    }

    private static Pillager commander(ServerLevel level, Encounter e, Pillager p, long now) {
        var c = e.captain == null ? null : e.members.get(e.captain);
        if (c == null || c.role != Role.CAPTAIN || e.arena && (e.squadCommand == null
                || !e.squadCommand.activeFor(c.id, now) || !e.id.equals(e.squadCommand.squadId()))) return null;
        var leader = SquadManager.loaded(level, e, c.id);
        return leader != null && leader.isAlive() && !leader.isNoAi()
                && SquadCoordinationPolicy.inCommandRange(true, leader.distanceToSqr(p)) ? leader : null;
    }

    boolean tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!critical(p)) {
            if (active()) {
                stop(m, p);
                issuer = focus = null;
                bearing.update(null, now, null, null, -1);
                mode = Mode.NORMAL;
            }
            return false;
        }
        if (m.peek != null) m.peek.cancel(level, e, m, p, now, "wounded", false);
        if (e.arena && e.conflict.evacuating(m.id)) e.conflict.interrupt(level, e, m, now);
        if (!active()) {
            e.phase.detachWounded(level, e, m, p);
            e.shortRange.release(m, p);
            m.reactionGoal = m.fallback = null;
            m.relocateUntil = m.nextMove = m.fallbackUntil = 0;
        }
        var captain = commander(level, e, p, now);
        UUID current = captain == null ? null : captain.getUUID();
        boolean changed = !active() || !Objects.equals(current, issuer);
        if (changed) {
            stop(m, p);
            issuer = current;
            if (captain != null && !p.isNoAi()) issue(level, e, m, p, captain, now);
        }
        boolean arrived = goal != null && p.position().distanceToSqr(goal) <= 1.44;
        if (route != null && !arrived && !following(level, e, m, p, now)) stop(m, p);
        Mode next = WoundedPolicy.decide(p.isAlive(), SquadTactics.health(p), captain != null, arrived, route != null);
        if (changed || mode != next) {
            mode = next;
            settled = now;
            TacticalTrace.log(level, e, m, switch (mode) {
                case RETREAT -> "WOUNDED_RETREAT";
                case REAR_SUPPRESS -> "WOUNDED_REAR";
                case STRANDED -> "WOUNDED_NO_ROUTE";
                default -> "WOUNDED_LAST_STAND";
            }, "issuer", issuer, "goal", goal, "pos", p.position());
        }
        if (mode == Mode.RETREAT) {
            GunnerBrain.maintainRunGait(level, e, m, p, now);
            return true;
        }
        route = null;
        GunnerBrain.stop(m, p);
        if (!p.isNoAi() && !e.paused() && !e.waiting()) defend(level, e, m, p, now);
        return true;
    }

    private void stop(Encounter.Member m, Pillager p) {
        goal = null;
        route = null;
        OpenProne.release(p);
        GunnerBrain.stop(m, p);
        GunnerBrain.stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
    }

    static Vec3 report(Encounter e, long now) {
        return e.target != null && e.lastSeen != null && WoundedPolicy.report(now, e.seenAt)
                ? e.lastSeen.add(0, 1, 0) : null;
    }

    /** Fix a rear line once, not a moving chase target. Prefer the actor's own lateral lane. */
    private void issue(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Pillager captain, long now) {
        Vec3 line = captain.position(), here = p.position(), known = report(e, now);
        Vec3 back = known != null ? line.subtract(known) : e.rear != null ? e.rear.subtract(line) : e.anchor.subtract(line);
        back = new Vec3(back.x, 0, back.z).normalize();
        if (back.lengthSqr() < .5) return; // No reliable rear axis: never infer the enemy's current location.
        Vec3 side = new Vec3(-back.z, 0, back.x);
        double depth = here.subtract(line).dot(back);
        if (depth >= 6) { goal = here; return; }
        double slot = Math.clamp(here.subtract(line).dot(side), -8, 8);
        for (int offset : new int[]{0, 3, -3, 6, -6, 9, -9}) {
            Vec3 candidate = line.add(back.scale(9)).add(side.scale(slot + offset));
            Vec3 point = SquadTactics.surface(level, candidate);
            if (point == null || !Perception.loadedBetween(level, here, point)
                    || !SquadCoordinationPolicy.inCommandRange(true, line.distanceToSqr(point))
                    || !free(level, e, m, point)) continue;
            Path path = p.getNavigation().createPath(BlockPos.containing(point), 0);
            if (path == null || !path.canReach() || path.getNodeCount() < 2
                    || !path.getNodePos(path.getNodeCount() - 1).equals(BlockPos.containing(point))
                    || !safeSteps(level, e, m, p, path, path.getNodeCount(), back)) continue;
            if (!p.getNavigation().moveTo(path, MovementState.RUN.speedMultiplier())) continue;
            goal = point;
            route = path;
            started = progress = now;
            best = here.distanceTo(goal);
            GunnerBrain.movement(m, p, MovementState.RUN);
            return;
        }
    }

    private static boolean free(ServerLevel level, Encounter e, Encounter.Member m, Vec3 point) {
        for (var other : e.members.values()) {
            if (other == m) continue;
            Vec3 claimed = other.wounded.goal;
            var ally = SquadManager.loaded(level, e, other.id);
            if (ally != null && (ally.distanceToSqr(point) < 4 || claimed != null && claimed.distanceToSqr(point) < 6.25))
                return false;
        }
        return true;
    }

    private static boolean safeSteps(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                     Path path, int count, Vec3 back) {
        Vec3 previous = p.position();
        int start = path.getNextNodeIndex();
        for (int i = start; i < Math.min(start + count, path.getNodeCount()); i++) {
            var feet = path.getNodePos(i);
            Vec3 step = Vec3.atBottomCenterOf(feet);
            if (back != null && step.subtract(p.position()).dot(back) < -1
                    || !level.hasChunkAt(feet) || !HazardSensor.cool(level, feet)
                    || !level.getFluidState(feet).isEmpty() || !level.noCollision(p, p.getBoundingBox().move(step.subtract(p.position()))))
                return false;
            for (var other : e.members.values()) if (other != m) {
                var ally = SquadManager.loaded(level, e, other.id);
                if (ally != null && FireControl.crossesAlly(previous, step, ally.getBoundingBox().inflate(p.getBbWidth() / 2)))
                    return false;
            }
            previous = step;
        }
        return true;
    }

    private boolean following(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        double remaining = p.position().distanceTo(goal);
        if (remaining < best - .35) { progress = now; best = remaining; }
        return !p.isNoAi() && m.movement == MovementState.RUN && p.getNavigation().getPath() == route
                && !route.isDone() && now - started <= 240 && now - progress <= 40 && free(level, e, m, goal)
                && safeSteps(level, e, m, p, route, 2, null);
    }

    final WoundedReserve reserve = new WoundedReserve();

    // Physical prone is not a suppression order. A precision defender needs a current body
    // point, not a reported area whose reserve can never open at typical sniper distances.
    static boolean areaRole(Role role, boolean low, boolean warned) {
        return low && role != Role.SNIPER && (!role.needsWarningShot() || warned);
    }

    static boolean directAim(Mode mode, boolean visible, long settledTicks) {
        return visible && (mode == Mode.LAST_STAND
                || (mode == Mode.REAR_SUPPRESS || mode == Mode.STRANDED) && settledTicks >= 20);
    }

    private void defend(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!Objects.equals(focus, e.target)) { focus = e.target; m.aimSince = -1; m.burst = 0; }
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        FireControl.observedReload(level, e, m, p, now, gun);
        if (gun != null && gun.reloading()) { m.aimSince = -1; return; }
        if (m.needsDraw || gun == null) {
            m.aimSince = -1;
            m.needsDraw = true;
            if (now >= m.nextDraw) {
                m.needsDraw = !TaczGunAdapter.draw(p);
                if (m.needsDraw) m.nextDraw = now + 40;
                else m.aiming = m.prone = false;
            }
            return;
        }
        FireControl.observeLoadout(level, e, m, gun);
        // No team reload grant, hard-cover claim or tactical top-off. Observe the old feed first.
        if (gun.loadedRounds() == 0 || gun.needsBolt()) {
            GunnerBrain.stance(m, p, false, false);
            m.aimSince = -1;
            FireControl.serviceWounded(level, e, m, p, now, gun);
            return;
        }
        double range = WoundedPolicy.envelope(Perception.classify(m.weapon), FireControl.range(m.role, e.environment));
        boolean low = OpenProne.active(p);
        // If the physical posture is unsafe, degrade to a visible-only role shot, never fake prone.
        boolean suppress = defending() && areaRole(m.role, low, m.warned);
        Vec3 incoming = rear() ? report(e, now) : null;
        var target = CombatTarget.resolve(level, e);
        double envelope = suppress ? Perception.scanRange(e.arena, m.role, false) : range;
        boolean visible = focus != null && Perception.visible(level, e, p, target, envelope)
                && focus.equals(target.getUUID()) && Perception.inView(p.getViewVector(1), target.getEyePosition().subtract(p.getEyePosition()));
        Vec3 point = visible ? FireControl.visiblePoint(level, e, p, target.getBoundingBox(), envelope, null) : null;
        visible = point != null;
        // Close personal defence remains a real named shot, not a way to refill the area allowance.
        if (visible && point.distanceTo(p.getEyePosition()) <= Math.min(16, range)) suppress = false;
        Vec3 report = bearing.update(focus, now, point, incoming, e.seenAt);
        // A team eye can orient a stranded defender without promoting a stale bearing to a shot.
        var eye = suppress && !visible && focus != null ? e.cover.observed(focus, now, 6) : null;
        boolean fresh = eye != null && e.cover.visualTick(focus) >= 0;
        if (fresh) report = new Vec3(eye.x(), eye.y(), eye.z());
        if (!visible && (suppress || rear())) point = report;
        if (point != null) p.getLookControl().setLookAt(point.x, point.y, point.z, 30F, 25F);
        boolean aim = point != null && (suppress || directAim(mode, visible, now - settled));
        if (aim && low && m.role == Role.SNIPER && point.distanceTo(p.getEyePosition()) > 16
                && (e.reactingToFirstContact(now) || e.withdrawing())) aim = false;
        if (m.aiming != gun.aiming()) m.aiming = gun.aiming();
        GunnerBrain.stance(m, p, aim, false);
        if (!aim || !m.aiming || !gun.aiming()) { m.aimSince = -1; return; }
        if (m.aimSince < 0) m.aimSince = now;
        var intent = suppress ? mode : Mode.LAST_STAND;
        if (!WoundedPolicy.fire(intent, suppress, visible, report != null, point.distanceTo(p.getEyePosition()), range,
                p.getNavigation().isDone() && p.getDeltaMovement().horizontalDistanceSqr() < .003,
                FireControl.readyWounded(m, gun, p.isSprinting(), now))) return;
        if (suppress) {
            var area = point;
            if (e.reactingToFirstContact(now) || e.withdrawing()
                    || !reserve.permits(now, visible, fresh, m.hurtUntil, area.distanceTo(p.getEyePosition()), range,
                    gun.loadedRounds(), gun.capacity(), () -> FireControl.lane(level, e, p, area),
                    () -> e.phase.healthyBacking(level, e, m, area, now))) return;
            FireControl.fireWoundedSuppression(level, e, m, p, now, area);
        }
        else {
            m.sight = point;
            m.sightAt = now;
            m.visibility = Perception.visibility(level, target);
            m.targetSpeed = target.getDeltaMovement().horizontalDistance();
            FireControl.fireWoundedRole(level, e, m, p, now);
        }
    }
}
