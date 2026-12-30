package com.example.tacztactical.core.hazard;

/** A single observation, not a retained game entity. A minecart with fuse -1 is inert. */
public record Hazard(Kind kind, Point at, int fuse) {
    public enum Kind {
        PRIMED_TNT(12, true), PRIMED_MINECART(12, true), LAVA(3, false), FIRE(2, false), MAGMA(2, false);

        public final double radius;
        public final boolean explosive;

        Kind(double radius, boolean explosive) {
            this.radius = radius;
            this.explosive = explosive;
        }
    }

    public record Point(double x, double y, double z) {
        public double distance(Point b) {
            double dx = x - b.x, dy = y - b.y, dz = z - b.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /** No influence outside the radius. Even a just-lit charge outranks a hot block. */
    public double threat(Point here) {
        if (kind.explosive && fuse < 0) return 0;
        double distance = here.distance(at);
        if (!(distance <= kind.radius)) return 0;
        double proximity = 1 - distance / kind.radius;
        return kind.explosive ? 8 + 8 * proximity + 4 * (1 - Math.min(fuse, 80) / 80.0)
                : (kind == Kind.LAVA ? 2 : 1) + proximity;
    }
}
