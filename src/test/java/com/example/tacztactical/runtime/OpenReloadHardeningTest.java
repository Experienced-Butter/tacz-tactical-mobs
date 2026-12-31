package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.team.OpenReloadMode;
import com.example.tacztactical.core.team.OpenReloadPolicy;
import com.example.tacztactical.core.team.OpenReloadPolicy.*;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.*;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadMode.*;
import static com.example.tacztactical.core.team.OpenReloadPolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

/** No world or TaCZ stubs. Positions and role limits from the archived M4 run, not new live data. */
class OpenReloadHardeningTest {
    private static final UUID OWNER = new UUID(1, 1), MG = new UUID(1, 2), FOCUS = new UUID(1, 3), COMMAND = new UUID(1, 4);
    private static final String GUN = "tacz:m4a1";
    private static final TeamPhasePlan PLAN = new TeamPhasePlan(Phase.HOLD_FIRE, 15116, 48, 1, Map.of(
            OWNER.toString(), new Assignment(Duty.OVERWATCH, Profile.STATIONARY, Optional.empty(), FOCUS.toString(), 0),
            MG.toString(), new Assignment(Duty.SUPPRESS, Profile.STATIONARY, Optional.empty(), FOCUS.toString(), 6)));

    @Test void disabledOrInvalidPropertiesCannotActivateTheExperiment() {
        for (var main : new String[]{null, "", "false", "1", "yes", " true"}) {
            assertEquals(OFF, parse(main, null));
            assertEquals(OFF, parse(main, "true"));
        }
        for (var invalid : new String[]{"", "1", "yes", "true ", "run"}) assertEquals(OFF, parse("true", invalid));
    }

    @Test void explicitModesAreArenaOnlyAndDoNotMutateJvmProperties() {
        assertEquals(STATIC_CONTROL, parse("true", null).forEncounter(true));
        assertEquals(STATIC_CONTROL, parse("TrUe", "FALSE").forEncounter(true));
        assertEquals(WALK_INTENT, parse("TRUE", "true").forEncounter(true));
        for (var mode : OpenReloadMode.values()) assertEquals(OFF, mode.forEncounter(false));
    }

    @Test void physicalFeedWaitsForIdleAndCountsTheChamberOnlyOnce() {
        var stack = new Object();
        var feed = new FireControl.OpenFeed<>(stack, GUN, 30, 15117);
        assertNull(feed.observe(stack, GUN, 30, 9, true, true));
        assertNull(feed.observe(stack, GUN, 30, 30, true, true)); // finishing is still reloading
        assertEquals(31, feed.observe(stack, GUN, 30, 30, true, false));
        assertEquals(10, feed.observe(stack, GUN, 30, 9, true, false)); // no increase
    }

    @Test void differentStackEvenOfTheSameModelCannotFinishOrKeepAnOldFeedPending() {
        var stack = new String("identical-value");
        var replacement = new String(stack);
        assertEquals(stack, replacement);
        var feed = new FireControl.OpenFeed<>(stack, GUN, 30, 15117);
        for (boolean loading : new boolean[]{true, false}) {
            assertEquals(-1, feed.observe(replacement, GUN, 30, 30, true, loading));
            assertEquals(-1, feed.observe(stack, "other", 30, 30, true, loading));
            assertEquals(-1, feed.observe(stack, GUN, 60, 60, true, loading));
            assertEquals(-1, feed.observe(stack, GUN, 30, 31, false, loading));
        }
    }

    private static Gun gun(int magazine, int capacity, boolean loading) {
        return new Gun(GUN, WeaponCategory.MID, magazine, capacity, true, loading, true);
    }

    private static Frame frame(long now, Gun gun, boolean lane, boolean hurt, double stress) {
        var gate = new Gate(COMMAND, FOCUS, true, true, true, false, PLAN);
        var ally = new Condition(true, 1, false, 0, gun(30, 30, false));
        var support = new Support(ally, true, lane, 0, now - 1);
        var here = now == 15155 ? new XZ(25.25, 99.61) : new XZ(25.51, 94.56);
        return new Frame(now, gate, OWNER, new Condition(true, 1, hurt, stress, gun), true, !gun.reloading(),
                new Route(HardCover.UNAVAILABLE, here, new XZ(27.60, 54.70), true), Map.of(MG, support));
    }

    private static OpenReloadPolicy started() {
        var p = new OpenReloadPolicy();
        assertEquals(GRANTED, p.request(frame(15117, gun(9, 30, false), true, false, 0)));
        assertEquals(MOVE, p.tick(1, frame(15117, gun(9, 30, true), true, false, 0)));
        assertTrue(p.blocksFire(OWNER));
        assertTrue(p.awaitingRearm(OWNER));
        return p;
    }

    @Test void returningToIdleUnblocksButCannotPromoteOverwatchOrExtendRange() {
        var p = started();
        for (long now = 15118; now < 15155; now++)
            assertEquals(MOVE, p.tick(1, frame(now, gun(9, 30, true), true, false, 0)));
        assertEquals(COMPLETED, p.tick(1, frame(15155, gun(30, 30, false), true, false, 0)));
        assertNull(p.active());
        assertFalse(p.blocksFire(OWNER));
        assertFalse(p.awaitingRearm(OWNER));
        assertFalse(PLAN.assignments().get(OWNER.toString()).activeFire());
        var env = BattleEnvironment.of(EnvironmentKind.BROKEN);
        var limit = FireControl.range(Role.CAPTAIN, env);
        assertEquals(42, limit);
        assertTrue(Math.hypot(27.60 - 25.51, 54.70 - 94.56) < limit);
        assertTrue(Math.hypot(27.60 - 25.25, 54.70 - 99.61) > limit);
        assertTrue(Math.hypot(27.60 - 26.43, 54.70 - 97.57) < FireControl.range(Role.MACHINE_GUNNER, env));
    }

    @Test void failedRearmDoesNotDiscardTheOnlyChanceToObserveTheOriginalCapacityLater() {
        var p = started();
        p.cancel();
        for (var sample : new Gun[]{null, gun(60, 60, false), gun(30, 30, true), gun(9, 30, false)}) {
            p.observeRearmed(OWNER, sample);
            assertTrue(p.awaitingRearm(OWNER));
            assertFalse(p.blocksFire(OWNER));
        }
        assertEquals(ALREADY_MOVED, p.request(frame(15118, gun(9, 30, false), true, false, 0)));
        p.observeRearmed(OWNER, gun(30, 30, false));
        assertFalse(p.awaitingRearm(OWNER));
        assertEquals(GRANTED, p.request(frame(15119, gun(9, 30, false), true, false, 0)));
    }

    @Test void lostLaneHitOrPressureEndsAuthorityWithoutRefundingAnUnfinishedFeed() {
        var loading = gun(9, 30, true);
        for (var sample : new Frame[]{frame(15118, loading, false, false, 0), frame(15118, loading, true, true, 0),
                frame(15118, loading, true, false, 1.5)}) {
            var p = started();
            assertEquals(sample.support().get(MG).lane() ? UNFIT : NO_COVERAGE, p.tick(1, sample));
            assertFalse(p.blocksFire(OWNER));
            assertTrue(p.awaitingRearm(OWNER));
            assertEquals(STALE_REQUEST, p.tick(1, frame(15119, gun(30, 30, false), true, false, 0)));
            assertTrue(p.awaitingRearm(OWNER));
        }
    }
}
