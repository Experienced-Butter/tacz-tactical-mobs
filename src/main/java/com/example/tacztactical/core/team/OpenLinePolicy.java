package com.example.tacztactical.core.team;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** One horizontal frame for the whole squad, never recomputed from individual movers. */
public final class OpenLinePolicy {
    private OpenLinePolicy() {}
    public static final double SPACING = 3.5;
    private static final double TURN = Math.cos(Math.toRadians(18));

    public record XZ(double x, double z) {
        public double distance(XZ other) { return Math.hypot(x - other.x, z - other.z); }
        double across(XZ front) { return z * front.x - x * front.z; }
        boolean valid() { return Double.isFinite(x) && Double.isFinite(z); }
    }
    public record Soldier(UUID id, int slot, XZ position, boolean fit) {}
    public record Station(int index, double offset, XZ ideal) {}
    public record Line(XZ center, XZ front, Map<UUID, Station> stations) {
        public Line { stations = Map.copyOf(stations); }
    }

    /** A preset OPEN alone isn't evidence. Require the live survey and a fresh visual report. */
    public static boolean authorized(boolean commanded, boolean plain, XZ report, long observed, long now) {
        return commanded && plain && report != null && report.valid() && observed >= 0
                && observed <= now && now - observed <= 12;
    }

    public static Line layout(Line previous, Collection<Soldier> roster, XZ report) {
        if (report == null || !report.valid()) return null;
        var live = new ArrayList<Soldier>();
        double x = 0, z = 0;
        for (var s : roster) if (s.fit) {
            if (!s.position.valid()) return null;
            live.add(s);
            x += s.position.x;
            z += s.position.z;
        }
        if (live.size() < 2) return null;
        var mean = new XZ(x / live.size(), z / live.size());
        boolean same = previous != null && previous.stations.size() == live.size()
                && live.stream().allMatch(s -> previous.stations.containsKey(s.id))
                && mean.distance(previous.center) < 6;
        var center = same ? previous.center : mean;
        double length = center.distance(report);
        if (!Double.isFinite(length) || length < 12) return null; // Never seize close combat.
        var front = new XZ((report.x - center.x) / length, (report.z - center.z) / length);
        if (same && front.x * previous.front.x + front.z * previous.front.z >= TURN) return previous;

        // Sort once by lateral projection to minimize crossings, even on a 180-degree turn.
        live.sort(Comparator.comparingDouble((Soldier s) -> s.position.across(front))
                .thenComparingInt(Soldier::slot).thenComparing(Soldier::id));
        var stations = new LinkedHashMap<UUID, Station>();
        for (int i = 0; i < live.size(); i++) {
            double offset = (i - (live.size() - 1) * .5) * SPACING;
            var point = new XZ(center.x - front.z * offset, center.z + front.x * offset);
            stations.put(live.get(i).id, new Station(i, offset, point));
        }
        return new Line(center, front, stations);
    }

    /** Translate the whole line sideways without changing its bearing or spacing. */
    public static Line shifted(Line line, double lateral) {
        if (line == null || !Double.isFinite(lateral)) return line;
        if (lateral == 0) return line;
        var center = new XZ(line.center.x - line.front.z * lateral, line.center.z + line.front.x * lateral);
        var stations = new LinkedHashMap<UUID, Station>();
        for (var entry : line.stations.entrySet()) {
            var s = entry.getValue();
            var ideal = new XZ(s.ideal.x - line.front.z * lateral, s.ideal.z + line.front.x * lateral);
            stations.put(entry.getKey(), new Station(s.index, s.offset, ideal));
        }
        return new Line(center, line.front, stations);
    }

    /** Snap to dry block centers. Each exclusive strip permits <= .5 lateral error, so even
     * asymmetric obstacle fallback leaves >= 2.5 blocks between neighboring goal projections. */
    public static XZ goal(Station station, XZ front, Predicate<XZ> safe) {
        var ideal = station.ideal;
        XZ best = null;
        double cost = 1.01;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            var cell = new XZ(Math.floor(ideal.x) + dx + .5, Math.floor(ideal.z) + dz + .5);
            double distance = cell.distance(ideal);
            if (distance >= cost || Math.abs(cell.across(front) - ideal.across(front)) > .50000001) continue;
            if (safe.test(cell)) { best = cell; cost = distance; }
        }
        return best;
    }

    public static boolean settled(boolean wasSettled, double distance) {
        return distance >= 0 && distance <= (wasSettled ? .90 : .48);
    }
}
