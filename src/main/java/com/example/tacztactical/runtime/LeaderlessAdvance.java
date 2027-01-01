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

/** One short, surveyed leg per survivor, never a command or a firing solution. */
final class LeaderlessAdvance {
    enum Step { FOLLOW, RESURVEY, RELEASE }
    record Leg(UUID focus, Vec3 goal, long started) {
        Step step(UUID target, long now, boolean owned) {
            if (!owned || !focus.equals(target) || now < started) return Step.RELEASE;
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

    /** With no commander, a dry fit long gun self-services in place instead of waiting for coverers. */
    static boolean emptyReload(Role role, WeaponCategory weapon, int loadedRounds) {
        return longGun(role) && weapon != null && weapon != WeaponCategory.CLOSE && loadedRounds == 0;
    }

    static boolean wave(Role role, long now, int slot) {
        return longGun(role) && Math.floorMod(now + slot, 8) == 0;
    }

    static boolean eligible(Role role, WeaponCategory weapon, UUID captain, boolean fit, boolean ready,
                            int rounds, boolean danger, long now, long observed, int freshness) {
        return captain == null && equipped(role, weapon, fit, ready, rounds, danger, now, observed, freshness);
    }

    static boolean equipped(Role role, WeaponCategory weapon, boolean fit, boolean ready,
                            int rounds, boolean danger, long now, long observed, int freshness) {
        return longGun(role) && weapon != null && weapon != WeaponCategory.CLOSE
                && fit && ready && rounds > 0 && !danger
                && ShortRangePolicy.fresh(now, observed, freshness);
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

    boolean hasRoom(UUID member) { return active(member) || legs.size() < 2; }

    void retain(Encounter e) { legs.keySet().retainAll(e.members.keySet()); }

    void release(Encounter.Member m, Pillager p, boolean evading) {
        var leg = legs.remove(m.id);
        if (leg == null || !m.terrain.owns(leg.goal())) return;
        if (evading) m.terrain.reset(); // Forget our route, but do not stop the hazard response.
        else GunnerBrain.stop(m, p);
    }

    boolean walk(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 report, int range, long now) {
        var arena = SquadManager.get(level).arena;
        var map = arena.terrain();
        var feet = p.position();
        var waypoint = waypoint(feet, p.getEyePosition(), report, range);
        if (waypoint == null || map == null || !arena.terrainCovers(feet) || !arena.terrainCovers(waypoint)) return false;
        var leg = legs.get(m.id);
        var step = leg == null ? Step.RESURVEY : leg.step(e.target, now, m.terrain.owns(leg.goal()));
        if (step == Step.RELEASE) return false;
        var goal = step == Step.RESURVEY ? GunnerBrain.searchGoal(map, p.blockPosition(), waypoint) : leg.goal();
        if (!validGoal(feet, goal, report) || !arena.terrainCovers(goal) || !Perception.loadedBetween(level, feet, goal)
                || !HazardSensor.cool(level, BlockPos.containing(goal))) return false;

        TeamPhaseDirector.lower(m, p);
        if (m.prone) return false;
        p.getLookControl().setLookAt(report.x, report.y, report.z, 30, 25);
        if (step == Step.RESURVEY) {
            GunnerBrain.stop(m, p);
            if (!m.terrain.move(level, e, m, p, goal, transferMode())) return false;
            legs.put(m.id, new Leg(e.target, goal, now));
            TacticalTrace.log(level, e, m, e.captain == null ? "LEADER_GUN_ADVANCE" : "NO_PLAN_ADVANCE",
                    "focus", TacticalTrace.code(e.target),
                    "distance", p.getEyePosition().distanceTo(report), "range", range, "pos", feet, "goal", goal);
        } else m.terrain.tick(level, e, m, p, now, true);
        return m.terrain.owns(goal); // tick can revoke the route on a map change or a skipped tick.
    }

    /** A long gun out of range transfers by RUN; WALK without a real moving shot is never a transfer. */
    static MovementState transferMode() { return MovementState.RUN; }
}
