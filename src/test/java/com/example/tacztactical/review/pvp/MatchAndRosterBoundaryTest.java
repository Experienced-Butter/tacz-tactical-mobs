package com.example.tacztactical.review.pvp;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner.Terrain;
import com.example.tacztactical.core.arena.ArenaRules.Snapshot;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.random.RandomGenerator;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.arena.ArenaOutcome.*;
import static com.example.tacztactical.core.arena.ArenaRules.evaluate;
import static com.example.tacztactical.core.doctrine.DoctrinePlanner.plan;
import static com.example.tacztactical.core.doctrine.DoctrineSelection.choose;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static org.junit.jupiter.api.Assertions.*;

class MatchAndRosterBoundaryTest {
    private static final class Roll implements RandomGenerator {
        private final double value;
        int calls;
        Roll(double value) { this.value = value; }
        @Override public long nextLong() { throw new AssertionError("unexpected integer roll"); }
        @Override public double nextDouble() { calls++; return value; }
    }

    @Test void exchangingTeamsOnlyExchangesTheWinnerAcrossAllLossFlags() {
        for (int flags = 0; flags < 16; flags++) {
            int red = (flags & 1) == 0 ? 0 : 7, blue = (flags & 2) == 0 ? 0 : 1;
            boolean rw = (flags & 4) != 0, bw = (flags & 8) != 0;
            for (long tick : new long[]{99, 100, 101}) {
                var result = evaluate(new Snapshot(red, 12, blue, 12.25, rw, bw, tick, 100));
                var mirrored = evaluate(new Snapshot(blue, 12.25, red, 12, bw, rw, tick, 100));
                assertEquals(switch (result) {
                    case DRAW -> DRAW;
                    case ONGOING -> ONGOING;
                    case RED_WIN -> BLUE_WIN;
                    case BLUE_WIN -> RED_WIN;
                }, mirrored, "flags=" + flags + " tick=" + tick);
            }
        }
    }

    @Test void aOneTickRemainingClockDoesNotRoundToItsDeadline() {
        for (long limit : new long[]{100, 72_000, (1L << 53) + 1, Long.MAX_VALUE}) {
            assertEquals(ONGOING, evaluate(new Snapshot(7, 1, 1, 2, false, false, limit - 1, limit)));
            assertEquals(BLUE_WIN, evaluate(new Snapshot(7, 1, 1, 2, false, false, limit, limit)));
        }
    }

    @Test void bothSidesFitTheSameFormationEvenWhenOneRollSuppressesTheSpecialist() {
        for (int players : new int[]{1, 2, 3, 4, 64}) for (int size = 0; size <= 7; size++) {
            for (var red : TacticalDoctrine.values()) for (var blue : TacticalDoctrine.values()) {
                var a = plan(red, players, size, new Roll(0));
                var b = plan(blue, players, size, new Roll(.99));
                assertEquals(a.size(), b.size(), red + " vs " + blue);
                assertFalse(a.isEmpty());
                assertTrue(a.size() + b.size() <= 14);
            }
        }
    }

    @Test void specialistProbabilityHasAnExclusiveUpperBoundaryForEveryDoctrine() {
        for (var d : TacticalDoctrine.values()) {
            Role specialist = DoctrineCatalog.profile(d).specialPreference();
            assertTrue(plan(d, 3, 5, new Roll(Math.nextDown(.8))).contains(specialist));
            assertTrue(plan(d, 3, 5, new Roll(.8)).stream().noneMatch(Role::isSpecial));
        }
    }

    @Test void coveredApproachAloneCannotUnlockEitherRangedSpecialist() {
        Terrain covered = new Terrain(true, false, false);
        for (var d : List.of(FIRE_SUPPORT, OVERWATCH)) {
            var roles = plan(d, 4, 7, covered, new Roll(0));
            assertTrue(roles.stream().noneMatch(Role::isSpecial));
            assertEquals(List.of(RIFLEMAN, ASSAULTER), roles.subList(0, 2));
            assertEquals(d == FIRE_SUPPORT, roles.contains(SHOTGUNNER));
        }
    }

    @Test void fullyDisabledNaturalPoolConsumesNoDrawAndCannotAffectExplicitTemplates() {
        var random = new Roll(.5);
        var weights = Map.of(ASSAULT, 0d, LINE_INFANTRY, -0d, OVERWATCH, 0d, FIRE_SUPPORT, 0d);
        assertTrue(choose(EnumSet.allOf(TacticalDoctrine.class), weights, random).isEmpty());
        assertEquals(0, random.calls);
        assertTrue(plan(ASSAULT, 4, 5, random).contains(CAPTAIN));
    }

    @Test void zeroWeightHolesAreSkippedWithExactlyOneRollPerSelection() {
        var weights = Map.of(LINE_INFANTRY, 0d, ASSAULT, 1d, FIRE_SUPPORT, 0d, OVERWATCH, 1d);
        for (double value : new double[]{0, .25, .5, .75, Math.nextDown(1d)}) {
            var random = new Roll(value);
            assertEquals(value < .5 ? ASSAULT : OVERWATCH, choose(null, weights, random).orElseThrow());
            assertEquals(1, random.calls);
        }
    }

    @Test void proportionalScalingPreservesTheFullSeededSelectionSequence() {
        var a = new Random(1234);
        var b = new Random(1234);
        var scaled = Map.of(LINE_INFANTRY, 40d, ASSAULT, 20d, FIRE_SUPPORT, 20d, OVERWATCH, 15d);
        for (int i = 0; i < 1000; i++) assertEquals(choose(null, null, a), choose(null, scaled, b));
    }
}
