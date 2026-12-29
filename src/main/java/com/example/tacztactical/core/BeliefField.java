package com.example.tacztactical.core;

import java.util.Optional;

/** Small local X/Z grid. All coordinates are zero-based coarse cell indices, not block positions.
 * One unit of advance budget updates one cell and reads at most four neighbours. Single writer. */
public final class BeliefField {
    public static final int MAX_SIDE = 32;
    public static final int RECOMMENDED_CELL_BLOCKS = 4;
    public static final int STEP_TICKS = 10;
    public static final double RETENTION = 0.90;
    public static final double TRANSFER_PER_EDGE = 0.12;
    public static final double MIN_POTENTIAL = 0.0001;

    public record Candidate(int x, int z, double score) {}

    private final int width, depth;
    private final boolean[] blocked;
    private final double[] coverage, pending;
    private final long[] observedAt;
    private double[] visible, staging;
    private int cursor;
    private long publishedTick;
    private long lastRequest;

    public BeliefField(int width, int depth, long startTick) {
        if (width < 1 || depth < 1 || width > MAX_SIDE || depth > MAX_SIDE || startTick < 0) {
            throw new IllegalArgumentException("Invalid grid or game tick");
        }
        this.width = width;
        this.depth = depth;
        publishedTick = lastRequest = startTick;
        blocked = new boolean[width * depth];
        coverage = new double[blocked.length];
        pending = new double[blocked.length];
        observedAt = new long[blocked.length];
        visible = new double[blocked.length];
        staging = new double[blocked.length];
    }

    private int index(int x, int z) {
        if (x < 0 || x >= width || z < 0 || z >= depth) throw new IndexOutOfBoundsException();
        return z * width + x;
    }

    private static double ratio(double v) {
        if (!(v >= 0 && v <= 1)) throw new IllegalArgumentException("Expected fraction in [0,1]");
        return v;
    }

    public void setPassable(int x, int z, boolean passable) {
        int i = index(x, z);
        if (blocked[i] == !passable) return;
        blocked[i] = !passable;
        if (!passable) visible[i] = staging[i] = pending[i] = 0;
        // Discard only the unfinished sweep: it may have crossed a newly closed edge.
        cursor = 0;
    }

    /** Fraction of the area currently watched by friendlies. Affects scouting, not movement. */
    public void setCoverage(int x, int z, double fraction) { coverage[index(x, z)] = ratio(fraction); }

    /** Reports may arrive before the next scheduled advance. A fresh clue is readable at once
     * but must not diffuse into historical frames while the field catches up. */
    public void observe(int x, int z, double confidence, long observedTick) {
        int i = index(x, z);
        if (observedTick < 0) throw new IllegalArgumentException("Invalid report tick");
        if (ratio(confidence) < MIN_POTENTIAL || blocked[i] || observedTick < observedAt[i]) return;
        lastRequest = Math.max(lastRequest, observedTick);
        pending[i] = observedTick == observedAt[i] ? Math.max(confidence, pending[i]) : confidence;
        observedAt[i] = observedTick;
        if (observedTick <= publishedTick) {
            double value = clueAt(i, publishedTick);
            if (value > visible[i]) {
                visible[i] = value;
                // Earlier cells may already have read this cell as a neighbour. Recompute from
                // the same published tick; never inject a historical report into staging again.
                cursor = 0;
            }
        } else if (i < cursor && observedTick <= publishedTick + STEP_TICKS) {
            staging[i] = Math.max(staging[i], clueAt(i, publishedTick + STEP_TICKS));
        }
    }

    public long publishedTick() { return publishedTick; }
    public double sample(int x, int z) { return current(index(x, z)); }

    private double clueAt(int i, long tick) {
        double value = pending[i] * Math.pow(RETENTION, (tick - observedAt[i]) / (double) STEP_TICKS);
        return value < MIN_POTENTIAL ? 0 : value;
    }

    private double current(int i) {
        return observedAt[i] > publishedTick ? Math.max(visible[i], clueAt(i, lastRequest)) : visible[i];
    }

    /** Returns cells processed, never more than budget. Repeated calls may finish the same tick. */
    public int advance(long now, int budget) {
        if (now < lastRequest || budget < 0) throw new IllegalArgumentException("Invalid time or budget");
        lastRequest = now;
        int steps = 0;
        while (steps < budget && now - publishedTick >= STEP_TICKS) {
            staging[cursor] = diffuse(cursor);
            if (observedAt[cursor] > publishedTick && observedAt[cursor] <= publishedTick + STEP_TICKS) {
                staging[cursor] = Math.max(staging[cursor], clueAt(cursor, publishedTick + STEP_TICKS));
            }
            steps++;
            if (++cursor == visible.length) {
                double[] old = visible;
                visible = staging;
                staging = old;
                cursor = 0;
                publishedTick += STEP_TICKS;
            }
        }
        return steps;
    }

    private double diffuse(int i) {
        if (blocked[i]) return 0;
        double flow = 0;
        int x = i % width;
        if (x > 0 && !blocked[i - 1]) flow += visible[i - 1] - visible[i];
        if (x + 1 < width && !blocked[i + 1]) flow += visible[i + 1] - visible[i];
        if (i >= width && !blocked[i - width]) flow += visible[i - width] - visible[i];
        if (i + width < visible.length && !blocked[i + width]) flow += visible[i + width] - visible[i];
        double value = (visible[i] + TRANSFER_PER_EDGE * flow) * RETENTION;
        return value < MIN_POTENTIAL ? 0 : value;
    }

    /** Low-frequency selection over at most MAX_SIDE squared cells. Ties are row-major.
     * Variance peaks at uncertain p=0.5; cells with no evidence or full coverage are excluded. */
    public Optional<Candidate> scoutCandidate() {
        int best = -1;
        double score = 0;
        for (int i = 0; i < visible.length; i++) {
            double p = current(i);
            double rank = 4 * p * (1 - p) * (1 - coverage[i]);
            if (!blocked[i] && rank > score) {
                best = i;
                score = rank;
            }
        }
        return best < 0 ? Optional.empty() : Optional.of(new Candidate(best % width, best / width, score));
    }
}
