package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static com.example.tacztactical.runtime.RecoveryScanAudit.Stage.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryScanAuditTest {
    private static final List<Integer> CELLS = IntStream.range(0, 120).boxed().toList();

    private static Map<String, Object> fields(RecoveryScanAudit audit) {
        var result = new HashMap<String, Object>();
        var pairs = audit.fields(4, 2, 0);
        for (int i = 0; i < pairs.length; i += 2) assertNull(result.put((String) pairs[i], pairs[i + 1]));
        return result;
    }

    @Test void onlyTracedArenaAttemptsWithMoversAreSampledAtMostOncePerHundredTicks() {
        assertNull(RecoveryScanAudit.sample(true, false, 2, 0, -1));
        assertNull(RecoveryScanAudit.sample(false, true, 2, 0, -1));
        assertNull(RecoveryScanAudit.sample(true, true, 0, 0, -1));
        assertNotNull(RecoveryScanAudit.sample(true, true, 2, 0, -1));
        assertNull(RecoveryScanAudit.sample(true, true, 2, 99, 0));
        assertNotNull(RecoveryScanAudit.sample(true, true, 2, 100, 0));
        assertNotNull(RecoveryScanAudit.sample(true, true, 2, 10, 100));
    }

    @Test void emptyDryGraphNeverReadsTheWorldOrInvokesPriority() {
        var audit = new RecoveryScanAudit();
        var field = new CoverField(null, null);
        assertTrue(field.candidates(List.of(), new double[]{-1, -1}, new int[2], Set.of(),
                f -> fail("no cell to prioritize"), audit).isEmpty());
        assertEquals(NO_DRY, audit.stage());
        assertEquals(1, fields(audit).get("scans"));
        audit.dryCell();
        CoverField.scan(List.of(), null, i -> fail("no adjacent cell"), audit);
        assertEquals(NO_ADJACENT, audit.stage());
        assertEquals(0, fields(audit).get("assessed"));
    }

    @Test void failedAssessmentsAreNotZeroWorkAndCannotCreateHidesOrProbes() {
        var audit = new RecoveryScanAudit();
        var result = CoverField.scan(CELLS, i -> i >= 10, i -> { audit.missingFace(); return null; }, audit);
        assertTrue(result.isEmpty());
        var row = fields(audit);
        assertEquals(NO_FACE, row.get("stage"));
        assertEquals(96, row.get("assessed"));
        assertEquals(96, row.get("noFace"));
        assertEquals(1, row.get("checkCuts"));
        assertEquals(24, row.get("unassessed"));
        assertEquals(14, row.get("preferredSkipped"));
        assertEquals(0, row.get("hides"));
        assertEquals(0, row.get("probes"));
        assertEquals(0, row.get("pathChecks"));
    }

    @Test void priorityAndAssessmentOrderMatchTheUnauditedScanIncludingResultCutoff() {
        var audit = new RecoveryScanAudit();
        var grouped = new ArrayList<Integer>();
        var checked = new ArrayList<Integer>();
        var control = new ArrayList<Integer>();
        var expected = CoverField.scan(CELLS, i -> i % 2 == 1, i -> { control.add(i); return i; });
        var actual = CoverField.scan(CELLS, i -> { grouped.add(i); return i % 2 == 1; },
                i -> { checked.add(i); return i; }, audit);
        assertEquals(CELLS, grouped);
        assertEquals(control, checked);
        assertEquals(expected, actual);
        var row = fields(audit);
        assertEquals(120, row.get("grouped"));
        assertEquals(60, row.get("preferred"));
        assertEquals(28, row.get("preferredSkipped"));
        assertEquals(32, row.get("assessed"));
        assertEquals(32, row.get("hides"));
        assertEquals(1, row.get("hideCuts"));
        assertEquals(0, row.get("checkCuts"));
        assertEquals(ENDPOINT_FILTERED, audit.stage());
        audit.endpoints(3);
        assertEquals(PROBES, audit.stage());
        assertEquals(3, fields(audit).get("probes"));
    }

    @Test void fullButNotTruncatedScansDoNotCountAsCutsAndBudgetsResetPerOrigin() {
        var audit = new RecoveryScanAudit();
        CoverField.scan(CELLS.subList(0, 96), i -> false, i -> { audit.missingFace(); return null; }, audit);
        CoverField.scan(CELLS.subList(0, 32), i -> fail("short scan"), i -> i, audit);
        var row = fields(audit);
        assertEquals(2, row.get("scans"));
        assertEquals(128, row.get("adjacent"));
        assertEquals(128, row.get("assessed"));
        assertEquals(96, row.get("grouped"));
        assertEquals(0, row.get("preferred"));
        assertEquals(0, row.get("unassessed"));
        assertEquals(0, row.get("checkCuts"));
        assertEquals(0, row.get("hideCuts"));
    }

    @Test void simultaneousLimitsCountBothCutsButTheSkippedTailOnlyOnce() {
        var audit = new RecoveryScanAudit();
        CoverField.scan(CELLS, null, i -> {
            if (i >= 64) return i;
            audit.missingFace();
            return null;
        }, audit);
        var row = fields(audit);
        assertEquals(1, row.get("checkCuts"));
        assertEquals(1, row.get("hideCuts"));
        assertEquals(24, row.get("unassessed"));
        assertEquals(32, row.get("hides"));
    }

    @Test void noFaceIsDistinctFromARejectedFace() {
        var audit = new RecoveryScanAudit();
        CoverField.scan(List.of(0, 1, 2), null, i -> {
            if (i == 0) audit.missingFace();
            else if (i == 1) audit.invalidSegment();
            else audit.reservedSegment();
            return null;
        }, audit);
        var row = fields(audit);
        assertEquals(FACE_FILTERED, row.get("stage"));
        assertEquals(1, row.get("noFace"));
        assertEquals(1, row.get("badSegment"));
        assertEquals(1, row.get("reserved"));
        assertEquals(0, row.get("hides"));
    }
}
