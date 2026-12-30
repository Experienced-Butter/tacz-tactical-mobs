package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Snapshot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static com.example.tacztactical.core.OrderType.*;
import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo.*;
import static org.junit.jupiter.api.Assertions.*;

class StrategicAdvisorTest {
    private static final List<Role> TEAM = List.of(RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER);

    private static Snapshot ready(OrderType current, int index, boolean search, long seen, long hit) {
        return new Snapshot(5, TEAM, true, .85, .6, 0, current, index, search, seen, hit, false);
    }

    private static Directive close(Snapshot s) {
        return StrategicAdvisor.advise(BattleEnvironment.of(CLOSE), DoctrineCatalog.profile(TacticalDoctrine.OVERWATCH), s);
    }

    @Test void freshContactAlternatesCoverAndMovementEvenForOverwatch() {
        OrderType current = null;
        for (int i = 0; i < 8; i++) {
            var d = close(ready(current, i, false, 3, 30));
            assertEquals(i % 2 == 0 ? SUPPRESS : FLANK, d.order());
            assertEquals(d.order() == FLANK, d.advance());
            assertEquals(CLOSE_BOUNDING, d.tempo());
            assertEquals(Set.of(ASSAULTER, SHOTGUNNER), d.maneuverRoles());
            assertEquals(Set.of(RIFLEMAN, CAPTAIN), d.baseOfFireRoles());
            assertTrue(d.coordinated());
            assertFalse(d.reason().isBlank());
            assertTrue(d.cadenceTicks() > 5 && d.cadenceTicks() < 70);
            current = d.order();
        }
    }

    @Test void searchSweepsThenConsolidatesWithoutImaginarySuppression() {
        var sweep = close(ready(SCOUT, 7, true, 0, 0));
        assertEquals(FLANK, sweep.order());
        assertTrue(sweep.advance());
        assertEquals(PRESSURE, sweep.tempo());
        var guard = close(ready(sweep.order(), 8, true, 100, 200));
        assertEquals(OVERWATCH, guard.order());
        assertFalse(guard.advance());
        assertTrue(close(ready(guard.order(), 9, true, 130, 230)).advance());
    }

    @Test void observationAndHitAgeThresholdsAreStrict() {
        assertEquals(CLOSE_BOUNDING, close(ready(null, 0, false, 80, 160)).tempo());
        assertTrue(close(ready(null, 0, false, 81, 160)).advance());
        var press = close(ready(HOLD, 0, false, 0, 161));
        assertEquals(PRESSURE, press.tempo());
        assertEquals(FLANK, press.order());
        assertEquals(SUPPRESS, close(ready(press.order(), 1, false, 0, Long.MAX_VALUE)).order());
    }

    @Test void repeatedIncomingFireDoesNotLockTheWholeSquadIntoSuppression() {
        for (var kind : List.of(CLOSE, BROKEN)) {
            OrderType previous = null;
            for (int i = 0; i < 6; i++) {
                var s = new Snapshot(5, TEAM, true, .9, .7, 0, previous, i, false, 0, 200, true);
                var d = StrategicAdvisor.advise(BattleEnvironment.of(kind), DoctrineCatalog.profile(TacticalDoctrine.FIRE_SUPPORT), s);
                assertEquals(i % 2 == 0 ? SUPPRESS : FLANK, d.order());
                previous = d.order();
            }
        }
    }

    @Test void fragilityAndLossesOverrideSearchPressure() {
        for (var s : List.of(
                new Snapshot(5, TEAM, true, .40, .36, 0, SUPPRESS, 1, true, 180, 500, false),
                new Snapshot(5, TEAM, true, .64, .08, 2, SUPPRESS, 1, true, 180, 500, false),
                new Snapshot(5, TEAM, true, .59, .18, 1, SUPPRESS, 1, true, 180, 500, true),
                new Snapshot(5, List.of(ASSAULTER, CAPTAIN), true, 1, 1, 0, SUPPRESS, 1, true, 180, 500, false))) {
            var d = close(s);
            assertEquals(DEFENSIVE, d.tempo());
            assertTrue(d.order() == HOLD || d.order() == OVERWATCH);
            assertFalse(d.advance());
            assertTrue(d.maneuverRoles().isEmpty());
        }
    }

    @Test void emptySquadDeadCaptainAndStaleMembershipCannotIssue() {
        for (List<Role> roles : List.of(List.<Role>of(), List.of(CAPTAIN), List.of(RIFLEMAN, ASSAULTER), TEAM)) {
            var d = close(new Snapshot(5, roles, roles != TEAM, 1, 1, 0, SUPPRESS, 10, false, 0, 0, false));
            assertEquals(INDEPENDENT, d.tempo());
            assertFalse(d.coordinated());
            assertFalse(d.advance());
            assertTrue(d.baseOfFireRoles().isEmpty());
        }
    }

    @Test void aRangedOnlyTeamDoesNotOrderAnEmptyFlank() {
        var ranged = List.of(CAPTAIN, MACHINE_GUNNER, RIFLEMAN, SNIPER);
        var d = close(new Snapshot(5, ranged, true, .8, .6, 0, SUPPRESS, 1, false, 0, 250, false));
        assertEquals(OVERWATCH, d.order());
        assertTrue(d.maneuverRoles().isEmpty());
        assertEquals(Set.copyOf(ranged), d.baseOfFireRoles());
        assertFalse(d.advance());
    }

    @Test void existingRetreatIsNotOverwrittenOrExtended() {
        for (var order : List.of(WITHDRAW_REAR, WITHDRAW_TEAM)) {
            var d = close(ready(order, 1, false, 5, 500));
            assertEquals(order, d.order());
            assertFalse(d.coordinated());
            assertFalse(d.advance());
        }
    }

    @Test void brokenAddsAControlledBoundAndOpenKeepsActualLegacyRotation() {
        assertEquals(List.of(SUPPRESS, FLANK, OVERWATCH, SUPPRESS), rotation(OPEN, TacticalDoctrine.LINE_INFANTRY));
        assertEquals(List.of(FLANK, SUPPRESS, FLANK, FLANK), rotation(OPEN, TacticalDoctrine.ASSAULT));
        assertEquals(List.of(SUPPRESS, SUPPRESS, OVERWATCH, SUPPRESS), rotation(OPEN, TacticalDoctrine.FIRE_SUPPORT));
        assertEquals(List.of(OVERWATCH, SUPPRESS, OVERWATCH, OVERWATCH), rotation(OPEN, TacticalDoctrine.OVERWATCH));
        assertEquals(List.of(SUPPRESS, FLANK, OVERWATCH, FLANK), rotation(BROKEN, TacticalDoctrine.LINE_INFANTRY));
        assertEquals(List.of(FLANK, SUPPRESS, FLANK, SUPPRESS), rotation(BROKEN, TacticalDoctrine.ASSAULT));
        assertEquals(List.of(SUPPRESS, SUPPRESS, OVERWATCH, FLANK), rotation(BROKEN, TacticalDoctrine.FIRE_SUPPORT));
        assertEquals(List.of(OVERWATCH, SUPPRESS, OVERWATCH, FLANK), rotation(BROKEN, TacticalDoctrine.OVERWATCH));
    }

    private static List<OrderType> rotation(EnvironmentKind env, TacticalDoctrine d) {
        return IntStream.range(0, 4).mapToObj(i -> StrategicAdvisor.advise(BattleEnvironment.of(env),
                DoctrineCatalog.profile(d), ready(null, i, false, 1, 2)).order()).toList();
    }

    @Test void negativeAndExtremeIndicesAreSafeAndRoleViewsAreImmutable() {
        var roles = new ArrayList<>(TEAM);
        var snapshot = new Snapshot(5, roles, true, 1, 1, 0, null, Integer.MIN_VALUE, false, -1, -1, false);
        roles.clear();
        var env = BattleEnvironment.of(BROKEN);
        var profile = DoctrineCatalog.profile(TacticalDoctrine.ASSAULT);
        var d = StrategicAdvisor.advise(env, profile, snapshot);
        assertEquals(d, StrategicAdvisor.advise(env, profile, snapshot));
        assertEquals(FLANK, d.order());
        assertEquals(TEAM, snapshot.aliveRoles());
        assertEquals(0, snapshot.ticksSinceSeen());
        assertThrows(UnsupportedOperationException.class, () -> d.maneuverRoles().clear());
        assertThrows(UnsupportedOperationException.class, () -> d.baseOfFireRoles().clear());
    }
}
