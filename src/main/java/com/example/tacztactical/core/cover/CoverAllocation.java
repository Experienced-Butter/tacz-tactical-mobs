package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.AccuracyModel;
import com.example.tacztactical.core.cover.CoverTactics.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToDoubleBiFunction;

/** Per-snapshot bipartite matching. Reservations never survive a call or cross encounters. */
final class CoverAllocation {
    private CoverAllocation() {}

    private record Option(Assignment assignment, double cost) {
        Candidate cover() { return assignment.cover(); }
    }
    private record CacheKey(Foot hide, boolean acceptSpread) {}

    static Plan plan(Field field, List<Member> members, List<Candidate> candidates,
                     List<Point> threats, ToDoubleBiFunction<Member, Candidate> pathCost) {
        var choices = new HashMap<Member, List<Option>>();
        var rejected = new HashMap<String, Rejection>();
        var owners = new HashMap<Foot, String>();
        var assessments = new HashMap<Foot, Assessment>();
        var peeks = new HashMap<CacheKey, Optional<Peek>>();

        if (!members.isEmpty() && !threats.isEmpty()) {
            for (Candidate c : candidates) {
                String previous = owners.put(c.hide(), c.id());
                if (previous != null && !previous.equals(c.id())) {
                    throw new IllegalArgumentException("Two cover ids for one hide: " + c.hide());
                }
                assessments.computeIfAbsent(c.hide(), p -> CoverTactics.assess(field, p, threats));
            }
        }
        for (Member m : members) {
            var options = new ArrayList<Option>();
            choices.put(m, options);
            if (rejected.put(m.id(), threats.isEmpty() ? Rejection.NO_THREATS : Rejection.NO_COVER) != null) {
                throw new IllegalArgumentException("Duplicate member: " + m.id());
            }
            if (threats.isEmpty()) continue;
            boolean relay = m.purpose() == Purpose.RELAY;
            boolean eligible = false, usable = false;
            for (Candidate c : candidates) {
                Assessment a = assessments.get(c.hide());
                if (!CoverTactics.allows(m.role(), a.status(), m.purpose())) continue;
                eligible = true;
                Optional<Peek> peek = Optional.empty();
                if (!relay) {
                    peek = peeks.computeIfAbsent(new CacheKey(c.hide(), m.acceptSpread()), k ->
                            CoverTactics.options(field, k.hide(), threats, a, k.acceptSpread()).stream().findFirst());
                    if (peek.isEmpty()) continue;
                }
                usable = true;
                double cost = pathCost.applyAsDouble(m, c);
                if (!Double.isFinite(cost) || cost < 0) continue;
                var assignment = new Assignment(m, c, a.status(), peek, relay ? Event.RELAY : Event.COVER_SELECT);
                options.add(new Option(assignment, cost + preference(assignment, threats.getFirst())));
            }
            if (!options.isEmpty()) rejected.put(m.id(), Rejection.CAPACITY);
            else if (usable) rejected.put(m.id(), Rejection.UNREACHABLE);
            else if (eligible) rejected.put(m.id(), Rejection.NO_PEEK);
        }

        var order = new ArrayList<>(members);
        order.sort(Comparator.comparing(Member::purpose).thenComparingInt(m -> choices.get(m).size())
                .thenComparing(Member::id));
        Map<String, Assignment> byCover = new TreeMap<>();
        for (Member m : order) match(m, choices, byCover, new HashSet<>());
        var assigned = new HashMap<String, Assignment>();
        for (Assignment a : byCover.values()) {
            assigned.put(a.member().id(), a);
            rejected.remove(a.member().id());
        }
        return new Plan(assigned, rejected);
    }

    private static double preference(Assignment a, Point enemy) {
        if (a.member().purpose() == Purpose.RELAY) return a.status() == Status.SAFE ? 0 : 8;
        double range = AccuracyModel.RANGE_BLOCKS.get(a.member().role().defaultWeapon());
        Peek p = a.peek().orElseThrow();
        double distance = Math.hypot(p.feet().x() + 0.5 - enemy.x(), p.feet().z() + 0.5 - enemy.z());
        return 0.25 * Math.abs(distance - range * 0.6) + Math.max(0, distance - range)
                + 4 * (p.exposure() - 1) + a.cover().hide().distance(p.feet());
    }

    /** Prefer free, separated slots before attempting to reroute an incumbent via an augmenting path. */
    private static boolean match(Member m, Map<Member, List<Option>> choices,
                                 Map<String, Assignment> byCover, Set<String> visited) {
        var options = new ArrayList<>(choices.get(m));
        options.sort(Comparator.comparing((Option o) -> byCover.containsKey(o.cover().id()))
                .thenComparingDouble(o -> o.cost() + crowding(o.cover(), byCover))
                .thenComparing(o -> o.cover().id()).thenComparingInt(o -> o.cover().hide().x())
                .thenComparingInt(o -> o.cover().hide().y()).thenComparingInt(o -> o.cover().hide().z()));
        for (Option o : options) {
            String id = o.cover().id();
            if (!visited.add(id)) continue;
            Assignment incumbent = byCover.get(id);
            if (incumbent == null || match(incumbent.member(), choices, byCover, visited)) {
                byCover.put(id, o.assignment());
                return true;
            }
        }
        return false;
    }

    private static double crowding(Candidate c, Map<String, Assignment> byCover) {
        double penalty = 0;
        for (Assignment other : byCover.values()) {
            if (!c.id().equals(other.cover().id())) {
                penalty += 2 * Math.max(0, 5 - c.hide().distance(other.cover().hide()));
            }
        }
        return penalty;
    }
}
