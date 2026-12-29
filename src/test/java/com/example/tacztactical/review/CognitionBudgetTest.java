package com.example.tacztactical.review;

import com.example.tacztactical.core.BeliefField;
import com.example.tacztactical.core.TimeSlicedScheduler;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CognitionBudgetTest {
    private static final UUID A = new UUID(0, 0), B = new UUID(0, 1);

    @Test void lateReportForPublishedFrameCannotCreateOrLosePotentialAcrossSlices() {
        // During a sweep, a delayed report may affect either the processed or unprocessed half.
        for (int source = 0; source < 2; source++) {
            var whole = new BeliefField(2, 1, 0);
            var split = new BeliefField(2, 1, 0);
            whole.observe(source, 0, 1, 0);
            whole.advance(10, 2);
            assertEquals(1, split.advance(10, 1));
            split.observe(source, 0, 1, 0);
            split.advance(10, 2); // Enough budget even when an outdated partial sweep is discarded.
            assertEquals(10, split.publishedTick());
            assertEquals(BeliefField.RETENTION, split.sample(0, 0) + split.sample(1, 0), 1e-12,
                    "One step from a unit clue must retain exactly one step's mass, source=" + source);
            for (int x = 0; x < 2; x++) assertEquals(whole.sample(x, 0), split.sample(x, 0), 1e-12);
        }
    }

    @Test void singletonZeroAndHugeBudgetsRespectStepBoundariesAndClock() {
        var field = new BeliefField(1, 1, 20);
        field.observe(0, 0, .8, 20);
        field.observe(0, 0, 1, 19);
        assertEquals(0, field.advance(55, 0));
        assertEquals(20, field.publishedTick());
        assertEquals(.8, field.sample(0, 0));
        assertThrows(IllegalArgumentException.class, () -> field.advance(54, 1));
        assertThrows(IllegalArgumentException.class, () -> field.advance(55, -1));
        assertEquals(1, field.advance(55, 1));
        assertEquals(2, field.advance(55, Integer.MAX_VALUE));
        assertEquals(50, field.publishedTick());
        assertEquals(.8 * Math.pow(BeliefField.RETENTION, 3), field.sample(0, 0), 1e-12);
    }

    @Test void closingLastOpenCellInvalidatesPendingAndStagedEvidence() {
        var field = new BeliefField(2, 1, 0);
        field.observe(1, 0, .6, 0);
        field.advance(10, 1); // A contribution to cell 0 is staged but not published.
        field.setPassable(1, 0, false);
        field.advance(10, 2);
        assertEquals(0, field.sample(0, 0));
        field.setPassable(0, 0, false);
        field.observe(0, 0, .5, 20);
        assertTrue(field.scoutCandidate().isEmpty());
        field.setPassable(0, 0, true);
        field.setPassable(1, 0, true);
        field.advance(40, 6);
        assertTrue(field.scoutCandidate().isEmpty());
        assertEquals(0, field.sample(1, 0));
    }

    @Test void malformedCoordinatesAndFractionsCannotAliasCellsOrAdvanceTime() {
        assertThrows(IllegalArgumentException.class, () -> new BeliefField(0, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new BeliefField(1, BeliefField.MAX_SIDE + 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new BeliefField(1, 1, -1));
        var field = new BeliefField(2, 2, 0);
        assertThrows(IndexOutOfBoundsException.class, () -> field.observe(2, 0, .8, 80));
        assertThrows(IndexOutOfBoundsException.class, () -> field.observe(-1, 1, .8, 80));
        assertThrows(IndexOutOfBoundsException.class, () -> field.setPassable(1, 2, false));
        assertThrows(IllegalArgumentException.class, () -> field.observe(1, 0, Double.NaN, 80));
        assertThrows(IllegalArgumentException.class, () -> field.observe(1, 0, 1, -1));
        assertThrows(IllegalArgumentException.class, () -> field.setCoverage(0, 0, 1.01));
        assertEquals(4, field.advance(10, 4));
        assertTrue(field.scoutCandidate().isEmpty());
    }

    @Test void overloadCanSkipATickWithoutReopeningItOrDroppingDeferredTasks() {
        var scheduler = new TimeSlicedScheduler(2, 1);
        var ran = new ArrayList<Long>();
        long first = scheduler.schedule(A, 0, 0, ran::add);
        scheduler.schedule(A, 0, 1, ran::add);
        scheduler.schedule(B, 0, 1, ran::add);
        assertEquals(0, scheduler.tick(9, 0));
        assertEquals(0, scheduler.tick(9, Integer.MAX_VALUE));
        assertEquals(3, scheduler.size());
        assertEquals(2, scheduler.tick(10, Integer.MAX_VALUE));
        assertFalse(scheduler.markDirty(first));
        assertFalse(scheduler.cancel(first));
        assertEquals(1, scheduler.tick(11));
        assertEquals(List.of(10L, 10L, 11L), ran);
    }

    @Test void failingCallbackCannotCorruptIndexesOrResumeWithinTheFailedTick() {
        var scheduler = new TimeSlicedScheduler(3, 2);
        var ran = new ArrayList<Long>();
        long failed = scheduler.schedule(A, 0, 0, t -> { throw new IllegalStateException("probe"); });
        scheduler.schedule(A, 0, 0, ran::add);
        assertEquals("probe", assertThrows(IllegalStateException.class, () -> scheduler.tick(0)).getMessage());
        assertFalse(scheduler.cancel(failed));
        assertEquals(1, scheduler.size());
        assertEquals(0, scheduler.tick(0));
        assertEquals(1, scheduler.tick(1));
        assertEquals(List.of(1L), ran);
    }

    @Test void selfDirtyThenCancelAndReplaceCannotBypassSquadBudget() {
        var scheduler = new TimeSlicedScheduler(3, 1);
        long[] handle = new long[1];
        var log = new ArrayList<Long>();
        handle[0] = scheduler.periodic(A, 0, 100, now -> {
            log.add(now);
            assertTrue(scheduler.markDirty(handle[0]));
            assertThrows(IllegalStateException.class, () -> scheduler.tick(now));
            if (now == 1) {
                assertTrue(scheduler.cancel(handle[0]));
                long replacement = scheduler.schedule(A, now, 20, log::add);
                assertTrue(scheduler.markDirty(replacement));
            }
        });
        for (int tick = 0; tick < 3; tick++) assertEquals(1, scheduler.tick(tick));
        assertEquals(List.of(0L, 1L, 2L), log);
        assertEquals(0, scheduler.size());
    }

    @Test void invalidScheduleAndTickRequestsAreSideEffectFree() {
        assertThrows(IllegalArgumentException.class, () -> new TimeSlicedScheduler(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new TimeSlicedScheduler(1, -1));
        var scheduler = new TimeSlicedScheduler(1, 1);
        assertThrows(IllegalArgumentException.class, () -> scheduler.periodic(A, 0, 0, t -> fail()));
        assertThrows(IllegalArgumentException.class, () -> scheduler.schedule(A, 0, -1, t -> fail()));
        assertThrows(ArithmeticException.class, () -> scheduler.schedule(A, Long.MAX_VALUE, 1, t -> fail()));
        assertEquals(0, scheduler.size());
        scheduler.schedule(A, 3, 0, t -> assertEquals(3, t));
        scheduler.tick(2);
        assertThrows(IllegalArgumentException.class, () -> scheduler.tick(1));
        assertThrows(IllegalArgumentException.class, () -> scheduler.tick(3, -1));
        assertThrows(IllegalArgumentException.class, () -> scheduler.tick(Long.MAX_VALUE));
        assertEquals(1, scheduler.tick(3));
    }
}
