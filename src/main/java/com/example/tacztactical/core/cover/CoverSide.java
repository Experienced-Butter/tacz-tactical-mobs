package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.cover.CoverTactics.Sight;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Local parking geometry, not a firing grant or a replacement for a full CoverTactics assessment. */
public final class CoverSide {
    private static final int RADIUS = 6;
    private static final int[][] FACES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private CoverSide() {}

    // Test the actual body ray, including lower cover that masks the abdomen but permits a standing shot.
    // A distant building, the ground below the soldier or an unknown voxel is not local protection.
    private static VoxelRay.Hit shield(Field field, Point feet, Point eye) {
        return shield(field, feet, eye, RADIUS);
    }

    private static VoxelRay.Hit shield(Field field, Point feet, Point eye, int radius) {
        var from = new Point(feet.x(), feet.y() + .68, feet.z());
        var hit = VoxelRay.trace(field, from, eye);
        if (hit.sight() != Sight.BLOCKED) return null;
        double dx = hit.x() + .5 - feet.x(), dz = hit.z() + .5 - feet.z();
        int y = (int) Math.floor(feet.y());
        if (dx * dx + dz * dz > radius * radius || !field.hard(hit.x(), y, hit.z())) return null;
        return hit;
    }

    /** A recovery scout can stop short of a crest, not on top of it or beside an exposed face. */
    public static boolean screenedStep(Field field, Foot feet, Point eye) {
        return eye != null && shield(field, feet.at(0), eye, 3) != null && field.walkable(feet);
    }

    /** A real shoulder has a walkable one-step lateral tuck with a wall in front of that tuck. */
    public static boolean protectedAt(Field field, Point feet, Point eye) {
        return protectedAt(field, feet, eye, RADIUS);
    }

    static boolean protectedAt(Field field, Point feet, Point eye, int radius) {
        if (eye == null) return false;
        if (shield(field, feet, eye, radius) != null) return true;
        int x = (int) Math.floor(feet.x()), z = (int) Math.floor(feet.z());
        for (var face : FACES) {
            int wx = x + face[0], wz = z + face[1];
            if ((eye.x() - wx - .5) * face[0] + (eye.z() - wz - .5) * face[1] <= .5) continue;
            for (int sign = -1; sign <= 1; sign += 2) {
                var tuck = new Foot(x + sign * face[1], (int) Math.floor(feet.y()), z - sign * face[0]);
                if (masks(field, tuck, tuck.x() + face[0], tuck.z() + face[1], eye, radius)) return true;
            }
        }
        return false;
    }

    private static boolean masks(Field field, Foot tuck, int x, int z, Point eye) {
        return masks(field, tuck, x, z, eye, RADIUS);
    }

    private static boolean masks(Field field, Foot tuck, int x, int z, Point eye, int radius) {
        if (!field.hard(x, tuck.y(), z)) return false;
        var hit = shield(field, tuck.at(0), eye, radius);
        return hit != null && hit.x() == x && hit.z() == z && field.walkable(tuck);
    }

    /** A nearby wall still AHEAD of the mover. Never fetch a refuge from a wall already passed.
     * Prefer an abdominal shield with a clear standing shot, then a firing shoulder, then a tuck.
     * Runtime supplies dry travel, occupancy and actual weapon/lane checks, not just voxel visibility. */
    public static Foot foothold(Field field, Point feet, Point eye, Predicate<Foot> available, Predicate<Foot> lane) {
        return foothold(field, feet, eye, available, lane, RADIUS);
    }

    public static Foot foothold(Field field, Point feet, Point eye, Predicate<Foot> available, Predicate<Foot> lane, int radius) {
        return foothold(field, feet, eye, available, lane, radius, false);
    }

    /** An authorised bound may look off axis, but must gain ground and finish behind a real wall.
     * Keep the ordinary, narrow local parking query independent of advance policy. */
    public static Foot nextStrongpoint(Field field, Point feet, Point eye, Predicate<Foot> available,
                                      Predicate<Foot> lane, int radius) {
        return foothold(field, feet, eye, available, lane, radius, true);
    }

    private static Foot foothold(Field field, Point feet, Point eye, Predicate<Foot> available,
                                  Predicate<Foot> lane, int radius, boolean advance) {
        if (eye == null) return null;
        double dx = eye.x() - feet.x(), dz = eye.z() - feet.z(), length = Math.hypot(dx, dz);
        if (!Double.isFinite(length) || !(length > (advance ? 2 : radius))) return null;
        int width = advance ? 10 : 3;
        int cx = (int) Math.floor(feet.x()), cz = (int) Math.floor(feet.z()), y = (int) Math.floor(feet.y());
        Foot best = null;
        double score = Double.POSITIVE_INFINITY;
        for (int x = cx - radius; x <= cx + radius; x++) for (int z = cz - radius; z <= cz + radius; z++) {
            double rx = x + .5 - feet.x(), rz = z + .5 - feet.z();
            if (rx * rx + rz * rz > radius * radius || rx * dx + rz * dz < .35 * length
                    || Math.abs(rx * dz - rz * dx) > width * length || !field.hard(x, y, z)) continue;
            for (var face : FACES) {
                if (rx * face[0] + rz * face[1] < .5 || dx * face[0] + dz * face[1] < .5 * length) continue;
                if (advance && ((dx - rx) * face[0] + (dz - rz) * face[1] <= .5
                        || rx * face[0] + rz * face[1] < 2)) continue;
                var tuck = new Foot(x - face[0], y, z - face[1]);
                if (!masks(field, tuck, x, z, eye, radius)) continue;
                for (int side = -1; side <= 1; side++) {
                    var goal = new Foot(tuck.x() + side * face[1], y, tuck.z() - side * face[0]);
                    double gx = goal.x() + .5 - feet.x(), gz = goal.z() + .5 - feet.z();
                    double distance = Math.hypot(gx, gz);
                    if (advance && (gx * dx + gz * dz < Math.max(1.5, .5 * distance) * length
                            || Math.hypot(dx - gx, dz - gz) >= length - 1)) continue;
                    if (distance > radius || gx * dx + gz * dz < -length || !field.walkable(goal)
                            || !protectedAt(field, goal.at(0), eye, advance ? RADIUS : radius) || !available.test(goal)) continue;
                    boolean clear = lane.test(goal);
                    if (side != 0 && !clear) continue;
                    // A good shot can win a nearby tie, not skip an entire line of cover.
                    double penalty = advance ? 2 : 7;
                    double cost = distance + (clear ? side == 0 ? 0 : penalty : 2 * penalty);
                    if (cost < score) { best = goal; score = cost; }
                }
            }
        }
        return best;
    }

    /** Non-empty only on the exposed side. Every witness is a real, dry hide behind the SAME wall. */
    public static List<Foot> behind(Field field, Point feet, Point eye) {
        if (eye == null || protectedAt(field, feet, eye)) return List.of();
        double dx = eye.x() - feet.x(), dz = eye.z() - feet.z(), length = Math.hypot(dx, dz);
        if (length < .001) return List.of();
        int cx = (int) Math.floor(feet.x()), cz = (int) Math.floor(feet.z()), y = (int) Math.floor(feet.y());
        var hides = new ArrayList<Foot>();
        for (int x = cx - RADIUS; x <= cx + RADIUS; x++) for (int z = cz - RADIUS; z <= cz + RADIUS; z++) {
            double rx = feet.x() - x - .5, rz = feet.z() - z - .5;
            if (rx * rx + rz * rz > RADIUS * RADIUS || rx * dx + rz * dz <= .35 * length
                    || Math.abs(rx * dz - rz * dx) > 3 * length || !field.hard(x, y, z)) continue;
            for (var face : FACES) {
                // Both the exposed soldier and the report must be past this wall's facing plane.
                if (rx * face[0] + rz * face[1] < .5
                        || (eye.x() - x - .5) * face[0] + (eye.z() - z - .5) * face[1] <= .5) continue;
                var tuck = new Foot(x - face[0], y, z - face[1]);
                if (masks(field, tuck, x, z, eye)) hides.add(tuck);
            }
        }
        hides.sort(Comparator.comparingDouble(h -> Math.hypot(h.x() + .5 - feet.x(), h.z() + .5 - feet.z())));
        return hides;
    }

    public static boolean station(Field field, Point from, Point goal, Point eye) {
        // Reject only stopping on the exposed face of local cover. An open-field goal is a
        // legitimate advance/route endpoint; freezing every protected departure would turn
        // the rear wall into a permanent cage even when the team must cross open ground.
        return eye == null || protectedAt(field, goal, eye) || behind(field, goal, eye).isEmpty();
    }

    /** Prefer a usable firing shoulder or low-wall shot; if all lanes fail, take the nearest dry hide.
     *  Only the runtime can check travel, occupancy, weapon range, allies and the actual muzzle lane. */
    public static Foot refuge(Field field, List<Foot> hides, Point eye, Predicate<Foot> available, Predicate<Foot> lane) {
        Foot fallback = null;
        for (var hide : hides) {
            if (available.test(hide)) {
                if (lane.test(hide)) return hide;
                if (fallback == null) fallback = hide;
            }
            var hit = shield(field, hide.at(0), eye);
            if (hit == null) continue;
            for (int sign = -1; sign <= 1; sign += 2) {
                var peek = new Foot(hide.x() + sign * (hit.z() - hide.z()), hide.y(),
                        hide.z() - sign * (hit.x() - hide.x()));
                if (field.walkable(peek) && available.test(peek) && protectedAt(field, peek.at(0), eye)
                        && lane.test(peek)) return peek;
            }
        }
        return fallback;
    }
}
