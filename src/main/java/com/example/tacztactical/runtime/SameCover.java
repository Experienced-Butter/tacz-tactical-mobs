package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.TeamSnapshot.Contact;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Predicate;

/** Geometry for movement only. A predicted opening is neither sight nor permission to shoot. */
final class SameCover {
    private SameCover() {}

    static boolean nearby(Vec3 a, Vec3 b) {
        return Math.abs(a.y - b.y) <= 1 && a.subtract(b).horizontalDistanceSqr() <= Contact.WALL_RANGE * Contact.WALL_RANGE;
    }

    // A one-cell wall plus up to one full intervening foot cell on EACH side. A longer
    // oblique ray still needs two close faces; a wall two blocks away is not shared.
    private static boolean nearFaces(double a, double b, int cell) {
        return cell - Math.min(a, b) < 2 && Math.max(a, b) - (cell + 1) < 2;
    }

    static boolean opposite(Vec3 a, Vec3 b, CoverConflictDirector.HardCell field) {
        if (!nearby(a, b)) return false;
        int y = (int) Math.floor(Math.max(a.y, b.y));
        // Cross a wall's mid-plane between opposite faces. Clipping a tiny corner of a
        // neighbouring cell is not enough to start a sortie. Check both wall orientations.
        for (int x = (int) Math.ceil(Math.min(a.x, b.x)); x + 1 <= Math.max(a.x, b.x); x++) {
            if (!nearFaces(a.x, b.x, x)) continue;
            int z = (int) Math.floor(a.z + (b.z - a.z) * ((x + .5 - a.x) / (b.x - a.x)));
            if (field.hard(x, y, z) || field.hard(x, y + 1, z)) return true;
        }
        for (int z = (int) Math.ceil(Math.min(a.z, b.z)); z + 1 <= Math.max(a.z, b.z); z++) {
            if (!nearFaces(a.z, b.z, z)) continue;
            int x = (int) Math.floor(a.x + (b.x - a.x) * ((z + .5 - a.z) / (b.z - a.z)));
            if (field.hard(x, y, z) || field.hard(x, y + 1, z)) return true;
        }
        return false;
    }

    static boolean turningCorner(Vec3 a, Vec3 b, CoverConflictDirector.HardCell field) {
        return nearby(a, b) && screened(a, b, field);
    }

    // For the opening estimate, even a partial corner obstruction matters.
    private static boolean screened(Vec3 a, Vec3 b, CoverConflictDirector.HardCell field) {
        int y = (int) Math.floor(Math.max(a.y, b.y));
        int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE;
        for (int i = 1; i < 24; i++) {
            double t = i / 24.0;
            int x = (int) Math.floor(a.x + (b.x - a.x) * t);
            int z = (int) Math.floor(a.z + (b.z - a.z) * t);
            if (lastX == x && lastZ == z) continue;
            lastX = x;
            lastZ = z;
            if (field.hard(x, y, z) || field.hard(x, y + 1, z)) return true;
        }
        return false;
    }

    static final int MAX_STEPS = 4; // Two sideways, two around. A recessed start may also need one approach.
    private static boolean recessed(Foot f, Vec3 other) {
        double dx = f.x() + .5 - other.x, dz = f.z() + .5 - other.z;
        return dx * dx + dz * dz > 3.5 * 3.5;
    }
    private record Route(Foot first, Foot end, int depth) {}

    // Breadth first: prefer an opening in one step, then the nearest corner. Only the first
    // cell is returned; subsequent cells are hints and must pass a fresh real step check.
    static Foot exit(Foot from, Vec3 other, Set<Foot> visited, Predicate<Foot> legalStep,
                     Predicate<Foot> walkable, CoverConflictDirector.HardCell field) {
        var seen = new HashSet<>(visited);
        seen.add(from);
        var queue = new ArrayDeque<Route>();
        queue.add(new Route(null, from, 0));
        Foot best = null;
        int depth = MAX_STEPS - visited.size();
        if (seen.stream().anyMatch(f -> recessed(f, other))) depth++;
        double bestDistance = Double.POSITIVE_INFINITY;
        while (!queue.isEmpty()) {
            var route = queue.remove();
            if (route.depth >= depth) continue;
            var end = route.end;
            for (int i = 0; i < 4; i++) {
                int sign = i % 2 == 0 ? -1 : 1;
                var to = new Foot(end.x() + (i < 2 ? sign : 0), end.y(), end.z() + (i < 2 ? 0 : sign));
                if (!seen.add(to)) continue;
                Vec3 center = new Vec3(to.x() + .5, to.y(), to.z() + .5);
                double d2 = center.subtract(other).horizontalDistanceSqr();
                if (d2 < 2.25 || !nearby(center, other) || !(route.depth == 0 ? legalStep : walkable).test(to)) continue;
                var first = route.depth == 0 ? to : route.first;
                if (!screened(center, other, field)) {
                    if (d2 < bestDistance) {
                        best = first;
                        bestDistance = d2;
                        depth = route.depth + 1;
                    }
                } else if (route.depth + 1 < depth) {
                    queue.add(new Route(first, to, route.depth + 1));
                }
            }
        }
        return best;
    }
}
