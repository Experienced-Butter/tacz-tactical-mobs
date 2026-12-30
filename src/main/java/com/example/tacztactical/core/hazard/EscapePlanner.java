package com.example.tacztactical.core.hazard;

import com.example.tacztactical.core.hazard.Hazard.Point;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Deterministic horizontal sampling. Terrain projection and bounded path probes belong to the caller. */
public final class EscapePlanner {
    private EscapePlanner() {}

    public static Optional<Hazard> primary(Point here, List<Hazard> hazards) {
        return hazards.stream().filter(h -> h.threat(here) > 0).max(Comparator.comparingDouble(h -> h.threat(here)));
    }

    /** Prefer the previous direction if repulsion cancels or the hazard is directly underfoot. */
    public static double direction(Point here, List<Hazard> hazards, double preferredAngle) {
        double x = 0, z = 0;
        for (Hazard h : hazards) {
            double dx = here.x() - h.at().x(), dz = here.z() - h.at().z();
            double weight = h.threat(here) / Math.max(0.01, Math.hypot(dx, dz));
            x += dx * weight;
            z += dz * weight;
        }
        return Math.hypot(x, z) < 1e-6 ? preferredAngle : Math.atan2(z, x);
    }

    /** Apply this to intermediate nodes too: don't cross a second blast zone to reach an attractive endpoint. */
    public static boolean safeStep(Point here, Point step, List<Hazard> hazards) {
        for (Hazard h : hazards) {
            if (!h.kind().explosive || h.fuse() < 0) continue;
            double before = here.distance(h.at()), after = step.distance(h.at());
            if (after <= h.kind().radius && (before > h.kind().radius || after + 0.25 < before)) return false;
        }
        return true;
    }

    public static boolean improves(Point here, Point exit, Hazard main, List<Hazard> hazards) {
        if (!(exit.distance(main.at()) > here.distance(main.at()) + 0.1) || !safeStep(here, exit, hazards)) return false;
        for (Hazard h : hazards) if (!h.kind().explosive && h.threat(exit) > 0) return false;
        return true;
    }

    public static List<Point> candidates(Point here, List<Hazard> hazards, Hazard main, double preferredAngle) {
        double angle = direction(here, hazards, preferredAngle);
        var choices = new ArrayList<Choice>();
        for (double radius : main.kind().explosive ? new double[]{8, 12} : new double[]{4, 7}) {
            for (int i = 0; i < 12; i++) {
                double turn = i * Math.PI / 6;
                Point point = new Point(here.x() + radius * Math.cos(angle + turn), here.y(),
                        here.z() + radius * Math.sin(angle + turn));
                if (!improves(here, point, main, hazards)) continue;
                // Prefer the closest safe ring. If neither clears the blast, maximize the distance gained.
                double cost = radius / 10 - Math.cos(turn);
                for (Hazard h : hazards) cost += h.threat(point);
                choices.add(new Choice(point, cost));
            }
        }
        choices.sort(Comparator.comparingDouble(Choice::cost));
        return choices.stream().map(Choice::point).toList();
    }

    private record Choice(Point point, double cost) {}
}
