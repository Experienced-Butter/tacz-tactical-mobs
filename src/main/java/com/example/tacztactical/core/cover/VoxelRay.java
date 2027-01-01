package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.cover.CoverTactics.Sight;

/** Bounded Amanatides-Woo traversal. Crossing an edge/corner advances all tied axes at once. */
public final class VoxelRay {
    private static final int MAX_CROSSINGS = 512;
    private static final double INF = Double.POSITIVE_INFINITY;
    private static final Hit UNKNOWN = new Hit(Sight.UNKNOWN, 0, 0);
    private static final Hit CLEAR = new Hit(Sight.CLEAR, 0, 0);

    private VoxelRay() {}
    public record Hit(Sight sight, int x, int z) {}

    public static Hit trace(Field field, Point from, Point to) {
        int x = floor(from.x()), y = floor(from.y()), z = floor(from.z());
        int ex = floor(to.x()), ey = floor(to.y()), ez = floor(to.z());
        long crossings = Math.abs((long) ex - x) + Math.abs((long) ey - y) + Math.abs((long) ez - z);
        if (crossings > MAX_CROSSINGS || !field.known(x, y, z) || !field.known(ex, ey, ez)
                || field.hard(x, y, z) || field.hard(ex, ey, ez)) return UNKNOWN;

        int sx = Integer.compare(ex, x), sy = Integer.compare(ey, y), sz = Integer.compare(ez, z);
        double dx = stride(to.x() - from.x()), dy = stride(to.y() - from.y()), dz = stride(to.z() - from.z());
        double tx = first(from.x(), to.x(), x, sx), ty = first(from.y(), to.y(), y, sy), tz = first(from.z(), to.z(), z, sz);
        while (x != ex || y != ey || z != ez) {
            double next = Math.min(tx, Math.min(ty, tz)) + 1e-12;
            if (tx <= next) { x += sx; tx = x == ex ? INF : tx + dx; }
            if (ty <= next) { y += sy; ty = y == ey ? INF : ty + dy; }
            if (tz <= next) { z += sz; tz = z == ez ? INF : tz + dz; }
            if (!field.known(x, y, z)) return UNKNOWN;
            if (field.hard(x, y, z)) return new Hit(Sight.BLOCKED, x, z);
        }
        return CLEAR;
    }

    private static int floor(double v) { return (int) Math.floor(v); }
    private static double stride(double delta) { return delta == 0 ? INF : 1.0 / Math.abs(delta); }
    private static double first(double v, double end, int cell, int step) {
        if (step == 0) return INF;
        return (step > 0 ? cell + 1.0 - v : v - cell) / Math.abs(end - v);
    }
}
