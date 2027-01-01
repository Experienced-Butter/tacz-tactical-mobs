package com.example.tacztactical.runtime;

import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class R34WatchWindowTest {
    @Test void slotZeroHasReceiptOpportunitiesButNoneOutsideTheRecordedHitWindows() {
        long start = 648008;
        var defence = new PersonalThreat();
        var shots = List.of(648019L, 648021L, 648025L, 648043L, 648045L, 648051L);
        // Optimistic upper bound: assume the captain remains posed and the lane stays clear.
        var opportunities = LongStream.range(start + 6, start + 48)
                .filter(t -> defence.watchDue(start, t, 0))
                .filter(t -> shots.stream().anyMatch(s -> TeamPhaseDirector.floorReady(true, true, false, start, s, t)))
                .boxed().toList();
        assertEquals(List.of(648020L, 648024L, 648028L, 648032L, 648044L, 648048L, 648052L), opportunities);
        assertTrue(opportunities.stream().allMatch(t -> t >= 648015 && t < 648015 + 40 || t >= 648044 && t < 648044 + 40));
        assertFalse(TeamPhaseDirector.floorReady(true, false, false, start, 648019L, 648020));
        assertFalse(TeamPhaseDirector.floorReady(false, true, false, start, 648019L, 648020));
    }

    @Test void twoSightingsCanSelectButAnExpiredOrBlockedSampleCannot() {
        UUID enemy = new UUID(0, 1);
        var first = new ThreatPriority.Sample(11, 648020);
        var second = new ThreatPriority.Sample(10, 648024);
        var focus = new ThreatPriority.Sample(40, 648024);
        var valid = new ThreatPriority.Contact(enemy, second, first, true);
        assertEquals(enemy, OverwatchOpportunity.close(648024, 32, focus, null, -1, List.of(valid)));
        assertNull(OverwatchOpportunity.close(648024, 32, focus, null, -1,
                List.of(new ThreatPriority.Contact(enemy, second, null, true))));
        assertNull(OverwatchOpportunity.choose(648024, 32, enemy,
                List.of(new ThreatPriority.Contact(enemy, second, first, false))));
        assertNull(OverwatchOpportunity.choose(648025, 32, enemy, List.of(valid)));
    }

    @Test void temporalConfirmationDoesNotAuthorizeAFirstSampleOutsideTheCurrentEnvelope() {
        UUID enemy = new UUID(0, 2);
        var focus = new ThreatPriority.Sample(45, 112);
        var sight = new ThreatPriority.Sample(19, 112);
        // An earlier observation made under a longer envelope can still be temporally fresh.
        var outside = new ThreatPriority.Contact(enemy, sight, new ThreatPriority.Sample(Math.nextUp(32d), 100), true);
        assertTrue(outside.confirmed(112));
        assertNull(OverwatchOpportunity.close(112, 32, focus, null, -1, List.of(outside)));
        assertNull(OverwatchOpportunity.choose(112, 32, null, List.of(outside)));
        var edge = new ThreatPriority.Contact(enemy, sight, new ThreatPriority.Sample(32, 100), true);
        assertEquals(enemy, OverwatchOpportunity.close(112, 32, focus, null, -1, List.of(edge)));
        assertEquals(enemy, OverwatchOpportunity.choose(112, 32, null, List.of(edge)));
        var stale = new ThreatPriority.Contact(enemy, sight, new ThreatPriority.Sample(32, 99), true);
        assertNull(OverwatchOpportunity.close(112, 32, focus, null, -1, List.of(stale)));
        assertNull(OverwatchOpportunity.choose(112, 32, null, List.of(stale)));
    }
}
