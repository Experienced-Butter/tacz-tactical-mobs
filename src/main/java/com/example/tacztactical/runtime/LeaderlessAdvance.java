package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.team.ShortRangePolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;

/** One short, surveyed leg per survivor, never a command or a firing solution. */
final class LeaderlessAdvance {
    enum Step { FOLLOW, RESURVEY, RELEASE }
    record Leg(UUID focus, Vec3 goal, long started, UUID anchor) {
        Leg(UUID focus, Vec3 goal, long started) { this(focus, goal, started, null); }
        MovementState gait() { return anchor == null ? transferMode() : MovementState.WALK; }

        Step step(UUID target, long now, boolean owned) {
            if (!owned || !focus.equals(target) || now < started) return Step.RELEASE;
            // Hand the next survey to the base gun instead of keeping it pinned to this leg.
            if (anchor != null && now - started >= 24) return Step.RELEASE;
            // Tick 40 is already this member's next survey slot. Never extend the old route.
            long age = now - started;
            if (age == 40) return Step.RESURVEY;
            return age < 40 ? Step.FOLLOW : Step.RELEASE;
        }
    }
    private final Map<UUID, Leg> legs = new HashMap<>();

    static boolean longGun(Role role) {
        return role == Role.RIFLEMAN || role == Role.MACHINE_GUNNER || role == Role.SNIPER;
    }

    /** Personal movement and empty-mag service only. Never substitute a role or a commander. */
    enum Scope {
        NONE, NO_PLAN, LEADERLESS, LONE_CAPTAIN, RELIEF;

        boolean independent() { return this == LEADERLESS || this == LONE_CAPTAIN; }

        boolean wave(long now, int slot) { return this != NONE && Math.floorMod(now + slot, 8) == 0; }

        private boolean accepts(WeaponCategory weapon) {
            return this != NONE && weapon != null && weapon != WeaponCategory.CLOSE;
        }

        boolean emptyReload(WeaponCategory weapon, int rounds) {
            return independent() && accepts(weapon) && rounds == 0;
        }

        boolean equipped(WeaponCategory weapon, boolean fit, boolean ready, int rounds, boolean danger,
                         long now, long observed, int freshness) {
            return accepts(weapon) && fit && ready && rounds > 0 && !danger
                    && ShortRangePolicy.fresh(now, observed, freshness);
        }

        // A relief bound can leave a blocked hide; walk checks the projected firing cell.
        boolean approach(double distance, int range, BooleanSupplier clearLane) {
            return this != NONE && Double.isFinite(distance) && distance > range
                    && (this == LEADERLESS || this == RELIEF || clearLane.getAsBoolean());
        }
    }

    static Scope reliefScope(Scope ordinary, Role role, boolean issuer, boolean available, boolean relieving) {
        if (!relieving || ordinary.independent()) return ordinary;
        if (!available) return Scope.NONE;
        return ordinary == Scope.NO_PLAN && (role == Role.RIFLEMAN || role == Role.MACHINE_GUNNER)
                || issuer && role == Role.CAPTAIN ? Scope.RELIEF : Scope.NONE;
    }

    static Scope scope(Encounter e, Encounter.Member m, UUID liveMember) {
        if (longGun(m.role)) return e.captain == null ? Scope.LEADERLESS : Scope.NO_PLAN;
        // Never infer casualties from the linked/fit/loaded subset of the roster.
        return e.arena && m.role == Role.CAPTAIN && m.id.equals(e.captain) && m.id.equals(liveMember)
                && e.members.size() == 1 && e.members.get(m.id) == m && m.missingSince < 0 && !m.wounded.active()
                ? Scope.LONE_CAPTAIN : Scope.NONE;
    }

    /** With no commander, a dry fit long gun self-services in place instead of waiting for coverers. */
    static boolean emptyReload(Role role, WeaponCategory weapon, int loadedRounds) {
        return longGun(role) && Scope.LEADERLESS.emptyReload(weapon, loadedRounds);
    }

    static boolean wave(Role role, long now, int slot) {
        return longGun(role) && Scope.LEADERLESS.wave(now, slot);
    }

    static boolean eligible(Role role, WeaponCategory weapon, UUID captain, boolean fit, boolean ready,
                            int rounds, boolean danger, long now, long observed, int freshness) {
        return captain == null && equipped(role, weapon, fit, ready, rounds, danger, now, observed, freshness);
    }

    static boolean equipped(Role role, WeaponCategory weapon, boolean fit, boolean ready,
                            int rounds, boolean danger, long now, long observed, int freshness) {
        return longGun(role) && Scope.LEADERLESS.equipped(weapon, fit, ready, rounds, danger, now, observed, freshness);
    }

    // Use this shooter's origin, not a common rally point. Aim the route two blocks inside the
    // actual limit to survive grid rounding; a clear shot ends it earlier, even between waves.
    static Vec3 waypoint(Vec3 feet, Vec3 eye, Vec3 report, int range) {
        if (report == null || range <= 2) return null;
        var delta = report.subtract(eye);
        double distance = delta.length();
        if (!Double.isFinite(distance) || distance <= range || delta.horizontalDistance() < 2) return null;
        double step = Math.min(6, Math.min(delta.horizontalDistance(), distance - range + 2));
        return feet.add(new Vec3(delta.x, 0, delta.z).normalize().scale(step));
    }

    static boolean validGoal(Vec3 feet, Vec3 goal, Vec3 report) {
        if (goal == null || report == null || Math.abs(goal.y - feet.y) > 1 || !(feet.distanceToSqr(goal) <= 49)) return false;
        var forward = report.subtract(feet);
        var remaining = report.subtract(goal);
        // The terrain search may snap past a steep, nearby horizontal projection.
        return remaining.x * forward.x + remaining.z * forward.z >= 0
                && remaining.horizontalDistance() + .75 < forward.horizontalDistance();
    }

    boolean active(UUID member) { return legs.containsKey(member); }

    // A two-block aiming margin must not veto an otherwise reachable firing position.
    // Only a new survey may shorten a leg. Never shuffle closer for a still-unreachable rear target.
    static Vec3 rangeEdge(Vec3 feet, Vec3 eye, Vec3 report, int range, Vec3 waypoint,
                          LongGunStandoff limits, UnaryOperator<Vec3> survey) {
        var delta = waypoint.subtract(feet);
        double length = delta.horizontalDistance();
        if (eye.distanceTo(report) > range + length + 1) return null;
        for (int trim = 1; trim <= 2 && length > trim; trim++) {
            var candidate = survey.apply(feet.add(delta.scale((length - trim) / length)));
            if (validGoal(feet, candidate, report) && limits.permits(candidate)
                    && candidate.add(eye.subtract(feet)).distanceTo(report) <= range) return candidate;
        }
        return null;
    }

    // RUN_READY makes both canFire and the director's firing readiness false. This exception
    // belongs only to the original mover and never grants readiness to shoot or start a leg.
    boolean continuingRun(Encounter.Member m, UUID target, TaczGunAdapter.State gun, long now) {
        var leg = legs.get(m.id);
        return leg != null && leg.gait() == MovementState.RUN && leg.step(target, now, m.terrain.transferring(leg)) != Step.RELEASE
                && sprintLockOnly(m, gun, now);
    }

    boolean anchoring(UUID id, UUID focus, long now) {
        for (var leg : legs.values())
            if (id.equals(leg.anchor()) && leg.step(focus, now, true) == Step.FOLLOW) return true;
        return false;
    }

    UUID anchor(UUID mover) {
        var leg = legs.get(mover);
        return leg == null ? null : leg.anchor();
    }

    // A local shot's cooldown must not tear down a healthy route. This is never firing readiness.
    boolean coolingWalk(Encounter.Member m, UUID focus, TaczGunAdapter.State gun, long now) {
        var leg = legs.get(m.id);
        return leg != null && leg.gait() == MovementState.WALK && m.movement == MovementState.WALK
                && leg.step(focus, now, m.terrain.transferring(leg)) == Step.FOLLOW
                && TeamPhaseDirector.operable(m, gun) && gun.loadedRounds() > 0 && !gun.sprintOnlyLock()
                && (now < m.nextShot || gun.shootCooldownMs() > 0) && m.reloadStarted < 0
                && now >= m.relocateUntil && now >= m.hurtUntil;
    }

    static boolean sprintLockOnly(Encounter.Member m, TaczGunAdapter.State gun, long now) {
        return m.movement == transferMode() && (m.runGaitActive || m.runTurning)
                && TeamPhaseDirector.operable(m, gun) && gun.sprintOnlyLock() && gun.loadedRounds() > 0
                && gun.shootCooldownMs() == 0 && gun.drawCooldownMs() == 0 && m.reloadStarted < 0
                && now >= m.nextShot && now >= m.relocateUntil && now >= m.hurtUntil;
    }

    boolean hasRoom(UUID member) { return active(member) || legs.size() < 2; }

    void retain(Encounter e) { legs.keySet().retainAll(e.members.keySet()); }

    void release(Encounter.Member m, Pillager p, boolean evading) {
        var leg = legs.remove(m.id);
        if (leg == null || !m.terrain.owns(leg.goal())) return;
        if (evading) m.terrain.reset(); // Forget our route, but do not stop the hazard response.
        else GunnerBrain.stop(m, p);
    }

    // No shooting authority here: the last leg must offer a lane from a real surveyed cell,
    // not necessarily from the blocked hide we are trying to leave. Never trim a danger veto.
    static Vec3 reliefGoal(Vec3 feet, Vec3 eye, Vec3 report, int range, Vec3 goal, LongGunStandoff limits,
                           UnaryOperator<Vec3> survey, java.util.function.Predicate<Vec3> clearLane) {
        if (!validGoal(feet, goal, report) || !limits.permits(goal)) return null;
        var offset = eye.subtract(feet);
        if (goal.add(offset).distanceTo(report) > range || clearLane.test(goal.add(offset))) return goal;
        var delta = report.subtract(feet);
        var side = new Vec3(-delta.z, 0, delta.x).normalize().scale(2);
        for (int sign : new int[]{1, -1}) {
            var other = survey.apply(goal.add(side.scale(sign)));
            if (validGoal(feet, other, report) && limits.permits(other)
                    && other.add(offset).distanceTo(report) <= range && clearLane.test(other.add(offset))) return other;
        }
        return null;
    }

    boolean walk(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 report, int range, long now,
                 Scope scope, UUID anchor) {
        var arena = SquadManager.get(level).arena;
        var map = arena.terrain();
        var feet = p.position();
        var waypoint = waypoint(feet, p.getEyePosition(), report, range);
        if (waypoint == null || map == null || !arena.terrainCovers(feet) || !arena.terrainCovers(waypoint)) return false;
        var leg = legs.get(m.id);
        var step = leg == null ? Step.RESURVEY : leg.step(e.target, now, m.terrain.transferring(leg));
        if (step == Step.RELEASE) return false;
        if (leg != null && leg.anchor() != null && scope != Scope.NO_PLAN) return false;
        var limits = scope == Scope.LONE_CAPTAIN ? LongGunStandoff.FREE
                : LongGunStandoff.capture(level, e, m, feet, report, range, scope == Scope.RELIEF);
        if (limits == null) return false;
        var goal = step == Step.RESURVEY ? GunnerBrain.searchGoal(map, p.blockPosition(), waypoint) : leg.goal();
        if (goal != null && !limits.permits(goal)) {
            var edge = step == Step.RESURVEY ? rangeEdge(feet, p.getEyePosition(), report, range, waypoint, limits,
                    candidate -> GunnerBrain.searchGoal(map, p.blockPosition(), candidate)) : null;
            if (edge == null) {
                if (TacticalTrace.enabled()) TacticalTrace.log(level, e, m, "LONG_GUN_HOLD", "stage", step,
                        "pos", feet, "goal", goal, "buffer", limits.radius(), "reports", limits.reports().size());
                return false;
            }
            goal = edge;
        }
        if (scope == Scope.RELIEF && step == Step.RESURVEY) {
            goal = reliefGoal(feet, p.getEyePosition(), report, range, goal, limits,
                    candidate -> arena.terrainCovers(candidate) ? GunnerBrain.searchGoal(map, p.blockPosition(), candidate) : null,
                    eye -> Perception.loadedBetween(level, eye, report) && FireControl.laneFrom(level, e, p, eye, report));
        }
        if (!validGoal(feet, goal, report) || !arena.terrainCovers(goal) || !Perception.loadedBetween(level, feet, goal)
                || !HazardSensor.cool(level, BlockPos.containing(goal))) return false;

        TeamPhaseDirector.lower(m, p);
        if (m.prone) return false;
        p.getLookControl().setLookAt(report.x, report.y, report.z, 30, 25);
        if (step == Step.RESURVEY) {
            GunnerBrain.stop(m, p);
            leg = new Leg(e.target, goal, now, scope == Scope.NO_PLAN ? anchor : null);
            if (!m.terrain.move(level, e, m, p, goal, leg.gait(), leg) || !m.terrain.transferring(leg)) return false;
            legs.put(m.id, leg);
        } else m.terrain.tick(level, e, m, p, now, true);
        if (!m.terrain.transferring(leg)) return false;
        if (!m.terrain.within(limits, p.getNavigation().getPath())) {
            // Navigation is released by the owner below execute(); a recovery step also wrote MoveControl.
            p.getMoveControl().setWantedPosition(feet.x, feet.y, feet.z, 0);
            return false;
        }
        if (step == Step.RESURVEY) {
            TacticalTrace.log(level, e, m, scope == Scope.RELIEF ? "REAR_RELIEF_ADVANCE"
                    : scope == Scope.LONE_CAPTAIN ? "LAST_SURVIVOR_ADVANCE"
                    : e.captain == null ? "LEADER_GUN_ADVANCE" : "NO_PLAN_ADVANCE",
                    "focus", TacticalTrace.code(e.target),
                    "distance", p.getEyePosition().distanceTo(report), "range", range, "pos", feet, "goal", goal,
                    "gait", leg.gait());
        }
        if (now - leg.started() == 8 && TacticalTrace.enabled())
            TacticalTrace.log(level, e, m, "TRANSFER_GAIT", "movement", m.movement, "sprint", p.isSprinting(),
                    "turning", m.runTurning, "navDone", p.getNavigation().isDone(), "pos", feet, "goal", goal);
        return true;
    }

    /** An unpaired transfer, in particular a lone survivor, always runs. */
    static MovementState transferMode() { return MovementState.RUN; }
}
