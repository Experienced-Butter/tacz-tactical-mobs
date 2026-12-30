package com.example.tacztactical.core.terrain;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.IntFunction;
import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;

/** Standalone server-thread benchmark, not included in the mod or in the JUnit suite. */
public final class PathOptimizationBenchmark {
    private static final int W = 73, N = W * W, WARM = 5, ROUNDS = 9;
    private static final ThreadMXBean BEAN = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static volatile long sink;
    static long visited; // injected into the isolated benchmark build by PathOptimization.java

    private record Query(int sx, int sz, int gx, int gz, boolean partial) {
        TerrainRoute run(TerrainMap map) {
            return (partial ? TerrainRouter.findPartial(map, sx, sz, gx, gz)
                    : TerrainRouter.find(map, sx, sz, gx, gz)).orElse(null);
        }
    }

    private record Scenario(String name, TerrainMap map, Query[] requests, int batches) {
        void run() {
            long check = 0;
            for (int b = 0; b < batches; b++) for (Query q : requests) {
                var r = q.run(map);
                check = 31 * check + (r == null ? -1 : Double.doubleToLongBits(r.cost()) + r.steps().size());
            }
            sink = check;
        }

        void measure() {
            int empty = 0, partial = 0;
            long digest = 0;
            visited = 0;
            for (Query q : requests) {
                var r = q.run(map);
                digest *= 31;
                if (r == null) { empty++; continue; }
                var last = r.steps().getLast();
                if (last.x() != q.gx || last.z() != q.gz) partial++;
                digest += Double.doubleToLongBits(r.cost()) + r.wetSteps();
                for (var step : r.steps()) digest = digest * 31 + map.index(step.x(), step.z());
            }
            long settled = visited;
            long[] times = new long[ROUNDS], bytes = new long[ROUNDS];
            for (int i = 0; i < ROUNDS; i++) {
                long startBytes = allocated(), start = System.nanoTime();
                run();
                times[i] = System.nanoTime() - start;
                bytes[i] = allocated() - startBytes;
            }
            Arrays.sort(times);
            Arrays.sort(bytes);
            double calls = (double) batches * requests.length;
            System.out.printf(Locale.ROOT, "%-13s n=%3d empty=%2d partial=%2d nodes=%6d ns/op=%9.1f B/op=%9.1f hash=%016x%n",
                    name, requests.length, empty, partial, settled, times[ROUNDS / 2] / calls,
                    allocated() < 0 ? -1 : bytes[ROUNDS / 2] / calls, digest);
        }
    }

    private static long allocated() {
        return BEAN != null && BEAN.isThreadAllocatedMemorySupported() && BEAN.isThreadAllocatedMemoryEnabled()
                ? BEAN.getThreadAllocatedBytes(Thread.currentThread().threadId()) : -1;
    }

    private static TerrainMap grid(IntFunction<TerrainMap.Kind> kind) {
        TerrainMap.Kind[] cells = new TerrainMap.Kind[N];
        Arrays.setAll(cells, kind);
        return new TerrainMap(W, W, 44, -84, cells, new int[N], new int[N]);
    }

    private static TerrainMap forest() throws Exception {
        String rows = String.join("", Files.readAllLines(Path.of("docs/live-forest-terrain-map-round2.txt")));
        if (rows.length() != N) throw new IllegalStateException("Expected a 73x73 snapshot");
        return grid(i -> switch (rows.charAt(i)) {
            case '.', ':', '+' -> GROUND;
            case '~' -> WATER;
            case '!' -> HAZARD;
            case '^' -> CLIFF;
            case '#' -> BLOCKED;
            default -> throw new IllegalArgumentException("Unexpected terrain symbol");
        });
    }

    private static String value(String line, String key) {
        int start = line.indexOf(" " + key + "=");
        if (start < 0) throw new IllegalArgumentException(key);
        return (line + " ").substring(start + key.length() + 2).split(" ", 2)[0];
    }

    private static int block(String[] xyz, int axis, int origin) {
        return (int) Math.floor(Double.parseDouble(xyz[axis])) - origin;
    }

    private static Query[] trace(TerrainMap map, String file) throws Exception {
        var queries = new ArrayList<Query>();
        var previous = new HashMap<String, Query>();
        var changes = new HashMap<String, String>();
        int repeats = 0, replan = 0, changed = 0, rejected = 0, skipped = 0;
        int prefix = 0, straight = 0, aligned = 0, alignedReplan = 0;
        for (String line : Files.readAllLines(Path.of("docs", file))) {
            if (line.contains(" event=TERRAIN_REPLAN ")) {
                replan++;
                if (line.contains(" reason=goal_changed")) {
                    changed++;
                    changes.put(value(line, "member"), line.split(" ", 2)[0]);
                }
            }
            if (line.contains(" event=TERRAIN_BLOCKED ") && line.contains(" reason=vanilla_rejected")) rejected++;
            if (!line.contains(" event=TERRAIN_PATH ")) continue;
            if (line.contains(" partial=true")) { skipped++; continue; } // original projected target not recorded
            String[] from = value(line, "from").split(","), end = value(line, "end").split(",");
            var q = new Query(block(from, 0, map.originX()), block(from, 2, map.originZ()),
                    block(end, 0, map.originX()), block(end, 2, map.originZ()), true);
            if (!map.walkable(q.sx, q.sz) || !map.ground(q.gx, q.gz)) { skipped++; continue; }
            String id = value(line, "member");
            Query last = previous.put(id, q);
            if (q.equals(last)) repeats++;
            var route = q.run(map);
            int dx = Math.abs(q.sx - q.gx), dz = Math.abs(q.sz - q.gz);
            if (route != null && route.dry() && route.detourCost() < 1e-9) {
                straight++;
                if (dx == 0 || dz == 0 || dx == dz) aligned++;
            }
            if (line.split(" ", 2)[0].equals(changes.remove(id))) {
                if (route != null && route.dry() && route.detourCost() < 1e-9 && (dx == 0 || dz == 0 || dx == dz)) alignedReplan++;
                var old = last == null ? null : last.run(map);
                boolean here = false;
                if (old != null && old.dry()) for (var s : old.steps()) {
                    if (here && s.x() == q.gx && s.z() == q.gz) { prefix++; break; }
                    if (s.x() == q.sx && s.z() == q.sz) here = true;
                }
            }
            queries.add(q);
        }
        System.out.printf("flat projection: onPreviousDrySuffix=%d octileMinimum=%d axialOrDiagonalMinimum=%d alignedGoalChanges=%d%n",
                prefix, straight, aligned, alignedReplan);
        System.out.printf("%s: usable=%d skipped=%d identicalPrevious=%d replans=%d changed=%d vanillaRejected=%d%n",
                file, queries.size(), skipped, repeats, replan, changed, rejected);
        if (queries.isEmpty()) throw new IllegalStateException(file);
        return queries.toArray(Query[]::new);
    }

    public static void main(String[] args) throws Exception {
        var forest = forest();
        var river = grid(i -> Math.abs(i % W - 36) <= (i / W == 35 ? 0 : 1) ? WATER : GROUND);
        var wall = grid(i -> i % W == 36 ? CLIFF : GROUND);
        var narrow = grid(i -> i % W % 12 == 6 && i / W != (i % W / 12 % 2 == 0 ? 12 : 60) ? BLOCKED : GROUND);
        var cross = new Query[14];
        var strict = new Query[14];
        var longForest = new Query[56];
        var random = new Random(707);
        for (int i = 0; i < cross.length; i++) {
            cross[i] = new Query(2 + i % 3, 8 + i * 4, 70 - i % 3, 61 - i * 4, true);
            strict[i] = new Query(cross[i].sx, cross[i].sz, cross[i].gx, cross[i].gz, false);
        }
        for (int i = 0; i < longForest.length;) {
            int a = random.nextInt(N), b = random.nextInt(N);
            if (forest.kindAt(a) == GROUND && forest.kindAt(b) == GROUND && Math.abs(a % W - b % W) > 20)
                longForest[i++] = new Query(a % W, a / W, b % W, b / W, true);
        }
        System.out.printf("JDK %s warm=%d measured=%d %s%n", Runtime.version(), WARM, ROUNDS, forest.summary());
        var scenarios = List.of(
                new Scenario("trace7v7", forest, trace(forest, "live-large-7v7-weight-trace.log"), 12),
                new Scenario("trace5v5", forest, trace(forest, "live-jungle-close-swap.log"), 16),
                new Scenario("forest-long", forest, longForest, 3),
                new Scenario("narrow", narrow, cross, 2),
                new Scenario("ford", river, cross, 4),
                new Scenario("partial-wall", wall, cross, 3),
                new Scenario("strict-wall", wall, strict, 3));
        for (int i = 0; i < WARM; i++) for (var scenario : scenarios) scenario.run();
        for (var scenario : scenarios) scenario.measure();
    }
}
