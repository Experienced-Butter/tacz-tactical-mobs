package com.example.tacztactical.core.team;

import com.example.tacztactical.core.team.RecoveryDetourPolicy.Failure;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose;
import com.example.tacztactical.core.team.TeamSnapshot.Destination;

import java.util.EnumMap;
import java.util.StringJoiner;

/** Bounded diagnostics for one recovery search. Never retains a world, route or lease. */
public final class RecoveryProbeAudit {
    public enum Fixed { COVER, RESERVATION, HEIGHT, COLLISION, ALLY, START_NODE, END_NODE, THREAT }
    private final EnumMap<Fixed, Integer> fixed = new EnumMap<>(Fixed.class);
    private int fixedTotal;
    private int smallestOverrun = Integer.MAX_VALUE;
    private String closest = "-";
    private StringJoiner detours;
    private int recorded;

    public void reject(Fixed reason) {
        fixed.merge(reason, 1, Integer::sum);
        fixedTotal++;
    }

    public int fixedTotal() { return fixedTotal; }

    /** Stable key order, no whitespace or '=' in a trace value. */
    public String fixedReasons() {
        if (fixed.isEmpty()) return "-";
        var parts = new StringJoiner("|");
        fixed.forEach((reason, n) -> parts.add(reason + ":" + n));
        return parts.toString();
    }

    /** Only a complete, measured default route may be compared with its own deadline. */
    public void overrun(int slot, Purpose purpose, int eta, int ceiling) {
        if (ceiling <= 0 || eta <= ceiling || eta == Integer.MAX_VALUE || eta - ceiling >= smallestOverrun) return;
        smallestOverrun = eta - ceiling;
        closest = slot + ":" + purpose + ":" + eta + ":" + ceiling;
    }

    public String closestOverrun() { return closest; }

    /** Only after a measured alternate failed accepts(). A late path may also be unsafe.
     * Keep exact doubles: rounding 1.00001 to 1.00 would hide a real rejection. */
    public void rejectedDetour(int slot, Failure fallback, Origin origin, Purpose purpose,
                               Destination dest, int ceiling, double toStart, double total) {
        if (recorded >= RecoveryDetourPolicy.SEARCHES) return;
        boolean late = dest.etaTicks() > ceiling;
        String reason;
        if (!Double.isFinite(total) || total < 0) reason = late ? "UNKNOWN_OR_NEAR+ETA" : "UNKNOWN_OR_NEAR";
        else if (!RecoveryDetourPolicy.edge(origin, true, total)) reason = late ? "EXPOSURE+ETA" : "EXPOSURE";
        else reason = late ? "ETA" : "OTHER_RULE";
        var f = dest.feet();
        if (detours == null) detours = new StringJoiner("|");
        detours.add(slot + ":" + (fallback == null ? "PRIMARY" : fallback) + ":" + origin + ":" + purpose
                + ":" + f.x() + "," + f.y() + "," + f.z() + ":" + dest.etaTicks() + "/" + ceiling
                + ":" + measurement(toStart) + ":" + measurement(total) + ":" + reason);
        recorded++;
    }

    private static String measurement(double value) {
        return Double.isFinite(value) && value >= 0 ? Double.toString(value) : "-";
    }

    public String detourDetails() { return detours == null ? "-" : detours.toString(); }
}
