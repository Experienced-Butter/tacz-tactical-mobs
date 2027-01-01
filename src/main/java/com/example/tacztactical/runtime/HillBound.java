package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** Additional endpoints only. Callers still own the movement slot, path and firing checks. */
final class HillBound {
    static final int MAX_TRAVEL = 12;
    record Step(Foot foot, double cost) {}
    private record Option(Vec3 goal, double cost) {}

    static boolean allowed(boolean recovery, boolean visual, boolean fit, boolean busy, int rounds, boolean danger) {
        return recovery && visual && fit && !busy && rounds > 0 && !danger;
    }

    // The destination must actually put the gun inside the 3-D range envelope. Reject cheap
    // geometric misses before spending any of the station's remaining vanilla path probes.
    static <T> SupportStation.Route<T> station(Field field, List<Step> steps, Vec3 feet, Vec3 eye, Vec3 report,
                                               int range, LongGunStandoff limits, Vec3 pivot,
                                               Function<Vec3, Vec3> ground, Predicate<Vec3> lane,
                                               Function<Vec3, T> path) {
        if (report == null || limits == null || !(eye.distanceTo(report) > range + 1)) return null;
        var offset = eye.subtract(feet);
        return find(field, steps, feet, report, f -> {
            var goal = CoverField.center(f);
            var muzzle = goal.add(offset);
            return muzzle.distanceTo(report) <= range - .25 && limits.permits(goal)
                    && (pivot == null || goal.distanceToSqr(pivot) >= 4 && ForwardHold.bounded(goal, pivot, report))
                    && goal.equals(ground.apply(goal)) && lane.test(muzzle);
        }, goal -> {
            var route = path.apply(goal);
            return route == null ? null : new SupportStation.Route<>(goal, route);
        });
    }

    static boolean timely(double travel, double speed, long ticks) {
        return travel > 0 && travel <= MAX_TRAVEL && speed > 0 && Double.isFinite(speed)
                && Math.ceil(travel / speed) < ticks;
    }

    static boolean timely(net.minecraft.world.level.pathfinder.Path path, Vec3 from, double speed, long ticks) {
        if (path == null || !path.canReach() || path.isDone()) return false;
        double travel = 0;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var next = Vec3.atBottomCenterOf(path.getNodePos(i));
            travel += next.distanceTo(from);
            from = next;
        }
        return timely(travel, speed, ticks);
    }

    static <T> T find(Field field, List<Step> steps, Vec3 feet, Vec3 report, Predicate<Foot> available,
                      Function<Vec3, T> checkedRoute) {
        if (report == null || steps.isEmpty()) return null;
        var delta = report.subtract(feet);
        double distance = delta.horizontalDistance();
        if (!(distance > MAX_TRAVEL) || !Double.isFinite(delta.lengthSqr())) return null;
        var axis = new Vec3(delta.x, 0, delta.z).normalize();
        var options = new ArrayList<Option>();
        for (var step : steps) {
            var f = step.foot();
            var goal = CoverField.center(f);
            var move = goal.subtract(feet);
            double rise = Math.abs(move.y), gain = distance - report.subtract(goal).horizontalDistance();
            if (!(step.cost() > 0 && step.cost() <= MAX_TRAVEL) || f.y() == Math.floor(feet.y)
                    || rise > 4 || rise > step.cost() || move.horizontalDistance() > MAX_TRAVEL
                    || gain < 2 || move.dot(axis) < .65 * step.cost() || step.cost() > gain + 4) continue;
            options.add(new Option(goal, step.cost() + rise * .5 - .5 * gain));
        }
        options.sort(Comparator.comparingDouble(Option::cost));
        var eye = CoverFront.point(report);
        int probes = 0;
        for (var option : options) {
            var goal = option.goal();
            var f = new Foot((int) Math.floor(goal.x), (int) goal.y, (int) Math.floor(goal.z));
            if (!CoverSide.screenedStep(field, f, eye) || !available.test(f)) continue;
            T route = checkedRoute.apply(goal);
            if (route != null) return route;
            if (++probes == SupportStation.MAX_PATHS) break;
        }
        return null;
    }

    private HillBound() {}
}
