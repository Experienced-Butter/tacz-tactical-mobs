package com.example.tacztactical.runtime;

/** Counts one sampled attempt across movers. No world, candidate, route or lease references. */
final class RecoveryScanAudit {
    enum Stage { NO_DRY, NO_ADJACENT, NO_FACE, FACE_FILTERED, ENDPOINT_FILTERED, PROBES }

    private static final int INTERVAL = 100;
    private int scans, dry, adjacent, grouped, preferred, preferredSkipped;
    private int assessed, noFace, badSegment, reserved, hides, checkCuts, hideCuts, probes;

    static RecoveryScanAudit sample(boolean arena, boolean tracing, int origins, long now, long last) {
        if (!arena || !tracing || origins == 0 || last >= 0 && now >= last && now - last < INTERVAL) return null;
        return new RecoveryScanAudit();
    }

    void dryCell() { dry++; }
    void missingFace() { noFace++; }
    void invalidSegment() { badSegment++; }
    void reservedSegment() { reserved++; }
    void endpoints(int count) { probes += count; }

    // -1 means the predicate wasn't run, not that it rejected every cell.
    void scanned(int cells, int priority, int checked, int returned, boolean checkLimit, boolean hideLimit) {
        scans++;
        adjacent += cells;
        assessed += checked;
        hides += returned;
        if (priority >= 0) {
            grouped += cells;
            preferred += priority;
            preferredSkipped += Math.max(0, priority - checked);
        }
        if (cells > checked) {
            if (checkLimit) checkCuts++;
            if (hideLimit) hideCuts++;
        }
    }

    Stage stage() {
        if (adjacent == 0) return dry == 0 ? Stage.NO_DRY : Stage.NO_ADJACENT;
        if (hides == 0) return noFace == assessed ? Stage.NO_FACE : Stage.FACE_FILTERED;
        return probes == 0 ? Stage.ENDPOINT_FILTERED : Stage.PROBES;
    }

    Object[] fields(int samples, int origins, int pathChecks) {
        return new Object[]{"stage", stage(), "samples", samples, "origins", origins, "scans", scans,
                "dry", dry, "adjacent", adjacent, "grouped", grouped, "preferred", preferred,
                "preferredSkipped", preferredSkipped, "assessed", assessed, "unassessed", adjacent - assessed,
                "checkCuts", checkCuts, "hideCuts", hideCuts, "noFace", noFace, "badSegment", badSegment,
                "reserved", reserved, "hides", hides, "probes", probes, "pathChecks", pathChecks};
    }
}
