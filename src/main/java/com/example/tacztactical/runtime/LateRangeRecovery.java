package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** A destination filter for the station's single movement lease. Not a fire order or a new issuer. */
final class LateRangeRecovery {
    static final int RADIUS = 24;

    private LateRangeRecovery() {}

    static boolean roster(int members, boolean screen, int shots, boolean idle, boolean quiet) {
        return members >= 2 && members <= 3 && !screen && shots > 0 && idle && quiet;
    }

    static boolean longRole(Role role) {
        return role == Role.RIFLEMAN || role == Role.MACHINE_GUNNER || role == Role.CAPTAIN;
    }

    // A short magazine may still deliver a direct shot. This does not confer suppression readiness.
    static boolean equipped(Role role, WeaponCategory category, boolean fit, boolean ready, int rounds,
                            boolean reload, boolean danger) {
        return longRole(role) && category != null && category != WeaponCategory.CLOSE
                && fit && ready && rounds > 0 && !reload && !danger;
    }

    static boolean outside(Vec3 eye, Vec3 report, int range, List<Point> threats) {
        if (report == null || range <= 2 || !(eye.distanceTo(report) > range)) return false;
        for (var other : threats) {
            if (!(eye.distanceToSqr(other.x(), other.y(), other.z()) > (double) range * range)) return false;
        }
        return true;
    }

    record Gun(boolean fit, boolean moving, boolean armed, boolean outside, boolean seesReport) {}

    static boolean stranded(List<Gun> guns) {
        boolean witnessed = false;
        for (var gun : guns) {
            if (!gun.fit) continue; // A wounded captain is neither a spotter nor a required partner.
            if (gun.moving) return false;
            if (!gun.armed) continue;
            if (!gun.outside) return false;
            witnessed |= gun.seesReport;
        }
        return witnessed;
    }

    /** Only friendly actors and the team's recent visual. Other reports can veto, never supply a target. */
    static boolean stranded(ServerLevel level, Encounter e, Vec3 report, long now) {
        var guns = new ArrayList<Gun>(e.members.size());
        for (var ally : e.members.values()) {
            var actor = SquadManager.loaded(level, e, ally.id);
            if (ally.missingSince >= 0 || actor == null || !actor.isAlive() || actor.isNoAi()) return false;
            boolean fit = !ally.wounded.active() && TeamPhaseDirector.fit(actor);
            boolean moving = !actor.getNavigation().isDone() && !ally.terrain.searching();
            var gun = fit ? TaczGunAdapter.snapshot(actor).orElse(null) : null;
            boolean armed = gun != null && gun.loadedRounds() > 0 && !gun.reloading() && ally.reloadStarted < 0;
            int range = FireControl.range(ally.role, e.environment);
            var eye = actor.getEyePosition();
            boolean local = ally.sight != null && ally.sightAt >= 0 && now >= ally.sightAt && now - ally.sightAt <= 10
                    && eye.distanceTo(ally.sight) <= range;
            boolean distant = armed && !local && outside(eye, report, range, e.cover.threats);
            guns.add(new Gun(fit, moving, armed, distant, distant && FireControl.laneFrom(level, e, actor, eye, report)));
        }
        return stranded(guns);
    }

    /** Require a real shield/one-step tuck and a standing lane at the very same dry cell.
     * Only the best few distinct eligible cells get a vanilla path probe. No open-field fallback. */
    static <T> SupportStation.Route<T> find(Field field, Vec3 feet, Vec3 eye, Vec3 report, int range,
                                            LongGunStandoff limits, Function<Vec3, Vec3> ground,
                                            Predicate<Vec3> lane, Function<Vec3, T> path) {
        if (limits == null || !outside(eye, report, range, limits.reports())
                || !(eye.distanceTo(report) <= range + RADIUS)) return null;
        var offset = eye.subtract(feet);
        var cells = new HashMap<Foot, Boolean>();
        Predicate<Foot> available = cell -> cells.computeIfAbsent(cell, f -> {
            var goal = CoverField.center(f);
            var projected = goal.add(offset);
            return projected.distanceTo(report) <= range - .5 && limits.permits(goal)
                    && goal.equals(ground.apply(goal)) && lane.test(projected);
        });
        for (int attempt = 0; attempt < SupportStation.MAX_PATHS; attempt++) {
            var cell = CoverSide.nextStrongpoint(field, CoverFront.point(feet), CoverFront.point(report),
                    available, available, RADIUS);
            if (cell == null) break;
            var goal = CoverField.center(cell);
            var route = path.apply(goal);
            if (route != null) return new SupportStation.Route<>(goal, route);
            cells.put(cell, false);
        }
        return null;
    }
}
