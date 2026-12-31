package com.example.tacztactical.core.team;

import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose;

import java.util.EnumMap;
import java.util.StringJoiner;

/** Bounded diagnostics for one default-path search. Never retains a world, route or lease. */
public final class RecoveryProbeAudit {
    public enum Fixed { COVER, RESERVATION, HEIGHT, COLLISION, ALLY, START_NODE, END_NODE, THREAT }
    private final EnumMap<Fixed, Integer> fixed = new EnumMap<>(Fixed.class);
    private int fixedTotal;
    private int smallestOverrun = Integer.MAX_VALUE;
    private String closest = "-";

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
}
