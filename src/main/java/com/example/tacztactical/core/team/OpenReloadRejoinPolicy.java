package com.example.tacztactical.core.team;

/** Bounded return toward the pre-reload position after the same gun is truly rearmed.
 * It never grants a fire order: ordinary planning decides whether the returning member may shoot. */
public final class OpenReloadRejoinPolicy {
    public static final int MAX_TICKS = 60;
    public static final double MAX_TRAVEL = 8.0, RANGE_MARGIN = 0.5, ARRIVED = 0.5;

    public enum Decision {
        DISABLED, COMMAND_LOST, NOT_REARMED, UNFIT, NO_COVER, ROUTE_UNSAFE,
        IN_RANGE, ARRIVED, MOVING, TIMED_OUT, DISTANCE_LIMIT
    }

    public record XZ(double x, double z) {
        public XZ {
            if (!Double.isFinite(x) || !Double.isFinite(z)) throw new IllegalArgumentException("non-finite position");
        }
        public double distance(XZ other) { return Math.hypot(x - other.x, z - other.z); }
    }

    /** start is the measured position before the reload retreat; threat is the reported focus point. */
    public record Route(XZ start, XZ position, XZ threat, double weaponRange) {
        public boolean valid() {
            return start != null && position != null && threat != null
                    && Double.isFinite(weaponRange) && weaponRange > 0 && weaponRange <= 512;
        }
        public double range() { return distanceToThreat(position); }
        public double remaining() { return position.distance(start); }
        public double previousRange() { return distanceToThreat(start); }
        private double distanceToThreat(XZ at) { return at.distance(threat); }
        public boolean inOwnRange() { return range() + RANGE_MARGIN <= weaponRange; }
    }

    /** Runtime geometry must supply safePath from the real corridor/footing scan for the current tick. */
    public record Gate(boolean enabled, boolean commandValid, boolean captainAlive, boolean healthy, boolean grounded,
                       boolean sameStack, boolean reloaded, boolean pinned, boolean safePath, boolean armedCover) {}

    public static Decision evaluate(long start, long now, double travelled, Gate g, Route r) {
        if (g == null || !g.enabled) return Decision.DISABLED;
        if (!g.commandValid || !g.captainAlive) return Decision.COMMAND_LOST;
        if (!g.sameStack || !g.reloaded) return Decision.NOT_REARMED;
        if (!g.healthy || !g.grounded || g.pinned) return Decision.UNFIT;
        if (!g.armedCover) return Decision.NO_COVER;
        if (!g.safePath || r == null || !r.valid()) return Decision.ROUTE_UNSAFE;
        if (now < start || travelled < 0 || !Double.isFinite(travelled)) return Decision.ROUTE_UNSAFE;
        if (r.remaining() <= ARRIVED) return Decision.ARRIVED;
        if (r.inOwnRange()) return Decision.IN_RANGE;
        if (now - start >= MAX_TICKS) return Decision.TIMED_OUT;
        if (travelled >= MAX_TRAVEL) return Decision.DISTANCE_LIMIT;
        return Decision.MOVING;
    }

    /** Advance only by the measured displacement since the previous accepted sample. */
    public static double travelled(double previous, XZ last, XZ current) {
        if (!Double.isFinite(previous) || previous < 0 || last == null || current == null) return Double.NaN;
        return previous + last.distance(current);
    }
}
