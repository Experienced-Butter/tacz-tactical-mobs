package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.ExposureWindowAudit.Finding;

/** Trace data only. Observe the existing one-side audit, never cast a second ray. */
public record ExposureWindowEvidence(Finding finding, String blocker) {
    public static ExposureWindowEvidence inspect(Field field, Foot hide, Assessment assessment, Side side, Point primary) {
        var observed = new ObservedField(field);
        var finding = ExposureWindowAudit.inspect(observed, hide, assessment, side, primary);
        // A solid endpoint is UNKNOWN and a solid exit cell is SOLID_CELL. Neither is a ray hit.
        return new ExposureWindowEvidence(finding, finding == Finding.PRIMARY_BLOCKED ? observed.firstHard : "-");
    }

    private static final class ObservedField implements Field {
        private final Field delegate;
        private String firstHard = "-";

        ObservedField(Field delegate) { this.delegate = delegate; }

        @Override public boolean known(int x, int y, int z) { return delegate.known(x, y, z); }
        @Override public boolean walkable(Foot feet) { return delegate.walkable(feet); }

        @Override public boolean hard(int x, int y, int z) {
            boolean hard = delegate.hard(x, y, z);
            if (hard && firstHard.equals("-")) firstHard = x + "," + y + "," + z;
            return hard;
        }
    }
}
