package com.example.tacztactical.runtime;

import java.util.UUID;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.runtime.FireControl.Outcome.*;
import static com.example.tacztactical.runtime.TeamPhaseDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class RejoinObservationTest {
    private final UUID command = new UUID(1, 1), focus = new UUID(1, 2), member = new UUID(1, 3);
    private final RejoinObservation watch = new RejoinObservation(command, focus, 40);

    @Test void acceptsTheCompletedFeedBeforeOrAfterPollingButNeverAnotherReload() {
        assertTrue(watch.accepts(true, true, true, true, command, focus, null, 40));
        assertTrue(watch.accepts(true, true, true, true, command, focus, null, -1));
        assertFalse(watch.accepts(true, true, true, true, command, focus, null, 41));
        assertFalse(watch.accepts(true, true, true, true, command, focus, member, 40));
    }

    @Test void focusAndLiveCommandMustBothStillBelongToTheObservation() {
        assertFalse(watch.accepts(true, true, true, true, command, member, null, 40));
        assertFalse(watch.accepts(true, true, true, true, command, null, null, 40));
        assertFalse(watch.accepts(true, true, true, true, null, focus, null, 40));
        assertFalse(watch.accepts(true, true, true, true, member, focus, null, 40));
    }

    @Test void observationStillRequiresWalkArenaAndMeasuredSameStackGain() {
        assertFalse(watch.accepts(false, true, true, true, command, focus, null, 40));
        assertFalse(watch.accepts(true, false, true, true, command, focus, null, 40));
        assertFalse(watch.accepts(true, true, false, true, command, focus, null, 40));
        assertFalse(watch.accepts(true, true, true, false, command, focus, null, 40));
    }

    @Test void onlyRealSuppressionBurstsCanProduceReturnReceipts() {
        assertTrue(suppressionReceipt("SUPPRESSIVE_BURST", SHOT));
        assertTrue(suppressionReceipt("SUPPRESSIVE_BURST", LAST_SHOT));
        assertFalse(suppressionReceipt("SUPPRESSIVE_CONTINUE", SHOT));
        assertFalse(suppressionReceipt("AIMED_FIRE", SHOT));
        assertFalse(suppressionReceipt("SUPPRESSIVE_BURST", WARNING));
        assertFalse(suppressionReceipt("SUPPRESSIVE_BURST", WAIT));
        assertFalse(suppressionReceipt("SUPPRESSIVE_BURST", END));
    }

    @Test void coverExpiresAfterEightTicksAndCannotCrossPlanOrActorBoundaries() {
        assertTrue(recentRejoinCover(member, command, 42L, 42, 50));
        assertFalse(recentRejoinCover(member, command, 42L, 42, 51));
        assertFalse(recentRejoinCover(member, command, 42L, 43, 50));
        assertFalse(recentRejoinCover(member, member, 42L, 42, 50));
        assertFalse(recentRejoinCover(member, command, null, 42, 50));
        assertFalse(recentRejoinCover(member, command, 51L, 42, 50));
        assertFalse(recentRejoinCover(member, command, Long.MIN_VALUE, 42, 50));
    }
}
