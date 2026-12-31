package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose;

import java.util.function.Predicate;

/** A late SEEK may start at the mob, not via the centre of the cell it already occupies.
 * This only nominates a prefix of a complete, checked vanilla path; it never certifies the rest. */
public final class RecoveryDeparturePolicy {
    private RecoveryDeparturePolicy() {}

    public static boolean candidate(Origin origin, Purpose purpose, int index, Point position,
                                    Foot start, Foot next, double length) {
        if (origin != Origin.EXPOSED || purpose != Purpose.SEEK_COVER || index != 0
                || position == null || start == null || next == null || !Double.isFinite(length)
                || RecoveryDetourPolicy.eta(length) <= RecoveryManeuverPolicy.SEEK_ETA
                || position.y() != start.y() || Math.floor(position.x()) != start.x()
                || Math.floor(position.z()) != start.z() || !adjacent(start, next)) return false;
        double centering = distance(position, start);
        double tail = length - (centering + distance(start.at(0), next));
        // Optimistic only for floating-point cancellation. The runtime recomputes the exact ETA.
        return tail >= -1e-9 && RecoveryDetourPolicy.eta(distance(position, next) + tail - 1e-9)
                <= RecoveryManeuverPolicy.SEEK_ETA;
    }

    private static double distance(Point p, Foot f) {
        return Math.hypot(p.x() - (f.x() + .5), p.z() - (f.z() + .5));
    }

    private static boolean adjacent(Foot a, Foot b) {
        return a.y() == b.y() && !a.equals(b) && Math.abs((long) a.x() - b.x()) <= 1
                && Math.abs((long) a.z() - b.z()) <= 1;
    }

    /** Stop if navigation drifted outside the checked cells while the first edge is active. */
    public static boolean inside(Foot start, Foot next, Point position) {
        return adjacent(start, next) && position.y() == start.y()
                && (Math.floor(position.x()) == start.x() || Math.floor(position.x()) == next.x())
                && (Math.floor(position.z()) == start.z() || Math.floor(position.z()) == next.z());
    }

    /** Check both flanks on a diagonal: the actual off-centre segment can cross either one. */
    public static boolean corridor(Foot start, Foot next, Predicate<Foot> clear) {
        if (!adjacent(start, next) || !clear.test(start) || !clear.test(next)) return false;
        return start.x() == next.x() || start.z() == next.z()
                || clear.test(new Foot(start.x(), start.y(), next.z()))
                && clear.test(new Foot(next.x(), start.y(), start.z()));
    }

    public static boolean exposure(double departure, double tail) {
        return RecoveryDetourPolicy.edge(Origin.EXPOSED, true, departure)
                && RecoveryDetourPolicy.edge(Origin.EXPOSED, false, tail);
    }
}
