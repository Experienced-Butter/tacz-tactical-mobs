package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.runtime.TeamExposureDirector.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.STATIONARY;
import static com.example.tacztactical.runtime.TeamPhaseDirector.floorReady;
import static org.junit.jupiter.api.Assertions.*;

class P0ReadinessRuntimeTest {
    private static final UUID C = new UUID(0, 1), R = new UUID(0, 2), E = new UUID(0, 3);
    private static final Set<UUID> LINK = Set.of(C, R);
    private static final Assignment MG = new Assignment(SUPPRESS, STATIONARY, Optional.empty(), "sector", 6);
    private static final Assignment WATCH = new Assignment(OVERWATCH, STATIONARY, Optional.empty(), "sector", 0);
    private static final TeamPhasePlan HOLD = new TeamPhasePlan(HOLD_FIRE, 100, 48, 1, Map.of("mg", MG, "r", WATCH));

    @Test void twoDirectSamplesReplaceTheWholeTableExactlyOnceAndNeverExtend() {
        var review = new TeamPhaseDirector.HoldReview();
        assertSame(HOLD, review.check(HOLD, 103, Set.of("mg")));
        assertSame(HOLD, review.check(HOLD, 103, Set.of("mg")));
        assertSame(HOLD, review.check(HOLD, 106, Set.of()));
        assertSame(HOLD, review.check(HOLD, 109, Set.of("mg")));
        var promoted = review.check(HOLD, 112, Set.of("mg", "r"));
        assertEquals(112, promoted.issuedAt());
        assertEquals(148, promoted.issuedAt() + promoted.leaseTicks());
        assertEquals(HOLD.minimumFire(), promoted.minimumFire());
        assertEquals(AIMED_FIRE, promoted.assignments().get("mg").duty());
        assertEquals(WATCH, promoted.assignments().get("r"));
        assertEquals(MG, HOLD.assignments().get("mg"));
        for (long tick = 113; tick <= 148; tick++) assertSame(promoted, review.check(promoted, tick, Set.of("r")));
    }

    @Test void skippedSampleAdvanceAndReloadNeverConvertALockedGun() {
        var review = new TeamPhaseDirector.HoldReview();
        assertSame(HOLD, review.check(HOLD, 103, Set.of("mg")));
        assertSame(HOLD, review.check(HOLD, 109, Set.of("mg")));
        var move = new TeamPhasePlan(LIMITED_ADVANCE, 100, 48, 1, HOLD.assignments());
        var reload = new TeamPhasePlan(HOLD_FIRE, 100, 48, 1, Map.of("mg", MG,
                "r", new Assignment(RELOAD, STATIONARY, Optional.empty(), "sector", 0)));
        for (long tick = 110; tick < 148; tick++) {
            assertSame(move, review.check(move, tick, Set.of("mg")));
            assertSame(reload, review.check(reload, tick, Set.of("mg")));
        }
    }

    @Test void coolingOnlyBridgedWithCurrentReceiptAndRealPose() {
        assertTrue(floorReady(true, true, true, 100, null, 100));
        assertFalse(floorReady(false, true, true, 100, 100L, 100));
        assertFalse(floorReady(true, false, true, 100, 100L, 100));
        assertFalse(floorReady(true, true, false, 100, 99L, 100));
        assertFalse(floorReady(true, true, false, 100, 101L, 100));
        assertTrue(floorReady(true, true, false, 100, 100L, 108));
        assertFalse(floorReady(true, true, false, 100, 100L, 109));
    }

    @Test void teamEntryIsFrozenAndCannotSeedPersonalContinuation() {
        var shared = new Observation(E, new Vec3(2, 65, 20), 88);
        var own = new Observation(E, new Vec3(3, 65, 21), 100);
        var reports = new HashMap<>(Map.of(C, shared));
        var entry = TeamExposureDirector.entry(R, E, LINK, reports, 100);
        assertEquals(Source.TEAM_AREA, entry.source());
        assertEquals(C, entry.reporter());
        assertNull(TeamExposureDirector.entry(R, E, LINK, reports, 101));
        assertNull(TeamExposureDirector.entry(R, E, LINK, reports, 87));
        assertNull(TeamExposureDirector.entry(R, C, LINK, reports, 100));
        assertNull(TeamExposureDirector.entry(R, E, Set.of(R), reports, 100));
        reports.put(R, own);
        assertEquals(Source.SELF_BODY, TeamExposureDirector.entry(R, E, LINK, reports, 100).source());
        var burst = new Burst();
        assertSame(shared, entry.pointFor(burst));
        assertFalse(burst.record(Intent.SUPPRESSIVE_ENTRY, FireControl.Outcome.WAIT, 100));
        assertTrue(burst.record(Intent.SUPPRESSIVE_ENTRY, FireControl.Outcome.SHOT, 100));
        assertNull(entry.pointFor(burst));
        assertFalse(burst.canContinue(E, 101));
        burst.seen(own);
        assertSame(own, entry.pointFor(burst));
        assertEquals(Intent.AIMED_FIRE, burst.intent(true, true, E, 102));
        assertFalse(burst.canContinue(E, 107));
    }
}
