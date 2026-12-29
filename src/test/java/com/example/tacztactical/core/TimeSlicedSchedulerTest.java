package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TimeSlicedSchedulerTest {
    private static final UUID A = new UUID(0, 0), B = new UUID(0, 1), C = new UUID(0, 2);

    @Test void budgetsDoNotResetWithDuplicateTickAndDeferredWorkSurvives() {
        var queue = new TimeSlicedScheduler(2, 1);
        var log = new ArrayList<String>();
        for (int i = 0; i < 3; i++) queue.schedule(A, 0, 2, t -> log.add("a"));
        queue.schedule(B, 0, 2, t -> log.add("b"));
        queue.schedule(C, 0, 2, t -> log.add("c"));
        assertEquals(0, queue.tick(1));
        assertEquals(2, queue.tick(2));
        assertEquals(List.of("a", "b"), log);
        assertEquals(0, queue.tick(2));
        assertEquals(1, queue.tick(3, 1));
        assertEquals("c", log.getLast());
        assertEquals(1, queue.tick(4));
        assertEquals(1, queue.tick(5));
        assertEquals(0, queue.size());
    }

    @Test void periodicTasksStaggerCoalesceAndSkipMissedPeriods() {
        var queue = new TimeSlicedScheduler(4, 2);
        var log = new ArrayList<Long>();
        long a = queue.periodic(A, 0, 5, log::add);
        long b = queue.periodic(B, 0, 5, log::add);
        assertEquals(1, queue.tick(0));
        assertEquals(1, queue.tick(1));
        assertTrue(queue.markDirty(a));
        assertTrue(queue.markDirty(a));
        assertEquals(1, queue.tick(2));
        assertTrue(queue.cancel(b));
        assertFalse(queue.cancel(b));
        assertFalse(queue.markDirty(b));
        assertEquals(0, queue.tick(6));
        assertEquals(1, queue.tick(7));
        assertEquals(1, queue.tick(100));
        assertEquals(List.of(0L, 1L, 2L, 7L, 100L), log);
        assertTrue(queue.cancel(a));
        assertEquals(0, queue.tick(105));
    }

    @Test void callbacksCanCancelAndEnqueueButCannotReenter() {
        var queue = new TimeSlicedScheduler(5, 2);
        long[] id = new long[1];
        id[0] = queue.periodic(A, 0, 1, tick -> {
            assertTrue(queue.cancel(id[0]));
            assertThrows(IllegalStateException.class, () -> queue.tick(tick + 1));
            queue.schedule(A, tick, 0, later -> assertEquals(1, later));
        });
        assertEquals(1, queue.tick(0));
        assertEquals(1, queue.tick(1));
        assertEquals(0, queue.size());
    }
}
