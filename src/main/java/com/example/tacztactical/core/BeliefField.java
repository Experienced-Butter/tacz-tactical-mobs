package com.example.tacztactical.core;

import com.example.tacztactical.core.terrain.TerrainMap;

import java.util.ArrayDeque;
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

    // Only allocate when a second report for a *different* frame overtakes the sweep.
    // Keep one report per cell/frame and bound overload: even 1.0 falls below MIN after 88 steps.
    private static final int HISTORY_LIMIT = 96;
    private record Clue(long tick, double confidence) {}
    private static final class History {
        final ArrayDeque<Clue> past = new ArrayDeque<>();

        void save(long tick, double confidence) {
            if (past.size() == HISTORY_LIMIT) past.removeFirst();
            past.addLast(new Clue(tick, confidence));
        }

        double contribution(long published) {
            // Retain the in-flight frame: a terrain change may restart this sweep.
            while (!past.isEmpty() && past.getFirst().tick <= published) past.removeFirst();
            Clue first = past.peekFirst();
            long next = published + STEP_TICKS;
            return first == null || first.tick > next ? 0 : decay(first.confidence, next - first.tick);
        }
    }

    private final int width, depth;
    private final boolean[] blocked;
    private final double[] coverage, pending, terrain;
    private final long[] observedAt;
    private History[] history;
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
        terrain = new double[blocked.length];
        java.util.Arrays.fill(terrain, 1.0);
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
        if (!passable) {
            visible[i] = staging[i] = pending[i] = 0;
            if (history != null) history[i] = null;
        }
        // Discard only the unfinished sweep: it may have crossed a newly closed edge.
        cursor = 0;
    }

    /** Fraction of the area currently watched by friendlies. Affects scouting, not movement. */
    public void setCoverage(int x, int z, double fraction) { coverage[index(x, z)] = ratio(fraction); }

    /**
     * Terrain overlay for the situational potential map: 1 is unrestricted dry ground, smaller
     * values make an edge leak potential more slowly and make the cell a less attractive scout
     * destination. Lava/ravine/unloaded cells belong on the hard passability layer instead.
     * Configure before new reports for a clean frame; changing it later restarts unfinished sweeps.
     */
    public void setTerrain(int x, int z, double mobility) {
        int i = index(x, z);
        double value = ratio(mobility);
        if (terrain[i] == value) return;
        terrain[i] = value;
        cursor = 0;
    }

    /** Apply static terrain first, then any additional live vetoes via setPassable. */
    public void setTerrain(int x, int z, TerrainMap.Kind kind) {
        setPassable(x, z, kind.walkable);
        setTerrain(x, z, kind.scoutingMobility);
    }

    /** Exposed for HUD/diagnostic overlays; never mirrored back into the world. */
    public double terrain(int x, int z) { return terrain[index(x, z)]; }
    public boolean passable(int x, int z) { return !blocked[index(x, z)]; }
    public double coverage(int x, int z) { return coverage[index(x, z)]; }

    /** Reports may arrive before the next scheduled advance. A fresh clue is readable at once
     * but must not diffuse into historical frames while the field catches up. */
    public void observe(int x, int z, double confidence, long observedTick) {
        int i = index(x, z);
        if (observedTick < 0) throw new IllegalArgumentException("Invalid report tick");
        if (ratio(confidence) < MIN_POTENTIAL || blocked[i] || observedTick < observedAt[i]) return;
        if (observedTick == observedAt[i] && confidence <= pending[i]) return;
        lastRequest = Math.max(lastRequest, observedTick);
        if (pending[i] > 0 && observedAt[i] > publishedTick && observedTick > observedAt[i]) {
            long earlier = (observedAt[i] - publishedTick - 1) / STEP_TICKS;
            if (earlier == (observedTick - publishedTick - 1) / STEP_TICKS) {
                // Two reports in the same pending frame: retain the strongest at a common age.
                confidence = Math.max(confidence, clueAt(i, observedTick));
            } else {
                if (history == null) history = new History[visible.length];
                if (history[i] == null) history[i] = new History();
                history[i].save(observedAt[i], pending[i]);
            }
        }
        pending[i] = confidence;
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
        return decay(pending[i], tick - observedAt[i]);
    }

    private static double decay(double confidence, long age) {
        double value = confidence * Math.pow(RETENTION, age / (double) STEP_TICKS);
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
            if (history != null && history[cursor] != null) {
                var older = history[cursor];
                staging[cursor] = Math.max(staging[cursor], older.contribution(publishedTick));
                if (older.past.isEmpty()) history[cursor] = null;
            }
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
        if (x > 0 && !blocked[i - 1]) flow += edge(i, i - 1) * (visible[i - 1] - visible[i]);
        if (x + 1 < width && !blocked[i + 1]) flow += edge(i, i + 1) * (visible[i + 1] - visible[i]);
        if (i >= width && !blocked[i - width]) flow += edge(i, i - width) * (visible[i - width] - visible[i]);
        if (i + width < visible.length && !blocked[i + width]) flow += edge(i, i + width) * (visible[i + width] - visible[i]);
        double value = (visible[i] + TRANSFER_PER_EDGE * flow) * RETENTION;
        return value < MIN_POTENTIAL ? 0 : value;
    }

    /** Symmetric conductance: water slows potential crossing in both directions. */
    private double edge(int a, int b) { return Math.min(terrain[a], terrain[b]); }

    /** Low-frequency selection over at most MAX_SIDE squared cells. Ties are row-major.
     * Variance peaks at uncertain p=0.5; cells with no evidence or full coverage are excluded. */
    public Optional<Candidate> scoutCandidate() {
        int best = -1;
        double score = 0;
        for (int i = 0; i < visible.length; i++) {
            if (blocked[i] || coverage[i] == 1 || terrain[i] == 0) continue;
            double p = current(i);
            // Water remains possible, but a dry candidate wins unless its uncertainty advantage is larger.
            double rank = 4 * p * (1 - p) * (1 - coverage[i]) * terrain[i];
            if (rank > score) {
                best = i;
                score = rank;
            }
        }
        return best < 0 ? Optional.empty() : Optional.of(new Candidate(best % width, best / width, score));
    }
}
