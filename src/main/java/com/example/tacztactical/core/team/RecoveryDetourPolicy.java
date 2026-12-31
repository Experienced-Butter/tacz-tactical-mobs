package com.example.tacztactical.core.team;

import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose;
import com.example.tacztactical.core.team.TeamSnapshot.Destination;

import java.util.List;

/** A filter for a second real path search, never a movement receipt. */
public final class RecoveryDetourPolicy {
    private RecoveryDetourPolicy() {}
    public static final int SEARCHES = 3, VISITS = 32;

    // Rotate through overflow on later searches instead of probing the same three hides forever.
    public static boolean probe(int offset, int ordinal) {
        return offset >= 0 && ordinal >= offset && ordinal - offset < SEARCHES;
    }

    public static int nextOffset(int offset, int rejected) {
        return rejected - offset > SEARCHES ? offset + SEARCHES : 0;
    }

    /** A screened or safe detour must stay hidden, even if the alternate path is short.
     * A SEEK may need to leave an open cell. Only its departure edge can spend the original budget. */
    public static boolean edge(Origin origin, boolean departure, double exposed) {
        return origin != null && (exposed == 0 || origin == Origin.EXPOSED && departure && exposed > 0 && exposed <= 1);
    }

    /** Also charge the off-centre approach to the first node. Edge filtering alone is insufficient. */
    public static boolean accepts(Origin origin, Purpose purpose, Destination destination, double exposed, double here) {
        return edge(origin, true, exposed) && RecoveryManeuverPolicy.routeCost(origin, purpose, destination, exposed, here);
    }

    // The closest point can be between two otherwise acceptable path nodes.
    public static boolean outsideThreats(Point from, Point to, List<Point> threats) {
        if (threats.isEmpty()) return false;
        double dx = to.x() - from.x(), dz = to.z() - from.z(), squared = dx * dx + dz * dz;
        for (var threat : threats) {
            double x = threat.x() - from.x(), z = threat.z() - from.z();
            double t = squared == 0 ? 0 : Math.clamp((x * dx + z * dz) / squared, 0, 1);
            if (!(Math.hypot(x - t * dx, z - t * dz) > FocusPolicy.IMMEDIATE_THREAT_RANGE_BLOCKS)) return false;
        }
        return true;
    }

    // Same conservative sampler for vanilla paths, alternative edges and execution.
    public static double segmentExposure(Field field, Point pos, Point next, List<Point> threats) {
        if (!outsideThreats(pos, next, threats)) return Double.POSITIVE_INFINITY;
        double dx = next.x() - pos.x(), dy = next.y() - pos.y(), dz = next.z() - pos.z();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz), exposed = 0;
        int steps = Math.max(1, (int) Math.ceil(length * 3));
        boolean previous = false;
        for (int j = 0; j <= steps; j++) {
            double t = (double) j / steps;
            double x = pos.x() + t * dx, y = pos.y() + t * dy, z = pos.z() + t * dz;
            boolean open = false;
            for (var threat : threats) {
                var eye = CoverTactics.ray(field, new Point(x, y + Stance.STANDING.eyeHeight, z), threat);
                var body = CoverTactics.ray(field, new Point(x, y + Stance.STANDING.torsoHeight, z), threat);
                if (eye == Sight.UNKNOWN || body == Sight.UNKNOWN) return Double.POSITIVE_INFINITY;
                open |= eye == Sight.CLEAR || body == Sight.CLEAR;
            }
            if (j > 0 && (open || previous)) exposed += length / steps;
            previous = open;
        }
        return exposed;
    }
}
