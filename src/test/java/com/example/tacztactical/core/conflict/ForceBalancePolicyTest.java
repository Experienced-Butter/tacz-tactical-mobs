package com.example.tacztactical.core.conflict;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.conflict.ForceBalancePolicy.*;
import static com.example.tacztactical.core.conflict.ForceBalancePolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

class ForceBalancePolicyTest {
    private static Own squad(double... health) {
        var roles = new ArrayList<>(Collections.nCopies(health.length, RIFLEMAN));
        roles.set(0, CAPTAIN);
        return measure(7, roles, true, health);
    }

    private static Recommendation review(Own own, int alive, double damage) {
        return decide(own, estimate(7, alive, damage, false), true, false);
    }

    @Test void lossesAreNotAnOrderWhenTheOpponentIsWorseOff() {
        var three = squad(.97, .95, .97);
        assertEquals(4, three.losses());
        assertEquals(HOLD, review(three, 2, 140).decision());
        assertEquals(HOLD, review(squad(.8, .9, .85, .9), 2, 0).decision());
        assertEquals(HOLD, review(squad(1, 1, 1, 1), 2, 160).decision());
    }

    @Test void healthyLargeTeamsAndTwoWoundedKeepFighting() {
        var healthy = squad(1, 1, 1, 1, 1, 1, 1);
        assertEquals(0, healthy.losses());
        assertEquals(HOLD, review(healthy, 7, 0).decision());
        assertEquals(HOLD, review(healthy, 6, 0).decision());
        var mixed = squad(.25, .2, 1, 1, 1, 1, 1);
        assertEquals(2, mixed.critical());
        assertEquals(HOLD, review(mixed, 4, 80).decision());
        assertEquals(HOLD, review(mixed, 7, 0).decision());
    }

    @Test void twiceThePowerIsInclusiveButOneWoundCanChangeIt() {
        var three = squad(1, 1, 1);
        var order = review(three, 6, 24);
        assertEquals(2, order.ratio());
        assertEquals(WITHDRAW_TEAM, order.decision());
        assertEquals("force_ratio", order.reason());
        assertEquals(HOLD, review(three, 6, 25).decision());
        assertEquals(HOLD, review(three, 5, 0).decision());
    }

    @Test void everySurvivorCriticalIsIndependentOfRatioButNeedsAnEnemy() {
        var disabled = squad(.3, .3, .2, .1, .25, .3);
        var order = review(disabled, 2, 160);
        assertEquals(6, disabled.critical());
        assertTrue(order.ratio() < 1);
        assertEquals(WITHDRAW_TEAM, order.decision());
        assertEquals("all_disabled", order.reason());
        assertEquals(HOLD, review(disabled, 0, 0).decision());
        assertEquals(HOLD, review(disabled, 1, 168).decision());
        assertEquals(HOLD, review(squad(.31, .1, .1), 2, 160).decision());
    }

    @Test void noNewOrderWithoutCaptainTeamAndEscape() {
        var enemy = estimate(7, 7, 0, false);
        var leaderless = measure(7, List.of(RIFLEMAN, SNIPER), true, .1, .1);
        assertEquals(HOLD, decide(leaderless, enemy, true, false).decision());
        assertEquals(HOLD, decide(squad(.1), enemy, true, false).decision());
        assertEquals(LAST_STAND, decide(squad(1, 1, 1), enemy, false, false).decision());
        assertEquals(LAST_STAND, decide(squad(.2, .3), enemy, false, false).decision());
        assertEquals(WITHDRAW_TEAM, decide(leaderless, estimate(7, 0, 0, false), true, true).decision());
        assertEquals(LAST_STAND, decide(leaderless, enemy, false, true).decision());
    }

    @Test void normalizedWeightsOnlyChangeTheValueOfWounds() {
        var roles = List.of(CAPTAIN, MACHINE_GUNNER, RIFLEMAN);
        assertEquals(3, measure(3, roles, true, 1, 1, 1).power());
        var captainHurt = measure(3, roles, true, .5, 1, 1);
        var gunnerHurt = measure(3, roles, true, 1, .5, 1);
        var rifleHurt = measure(3, roles, true, 1, 1, .5);
        assertTrue(captainHurt.power() < gunnerHurt.power());
        assertTrue(gunnerHurt.power() < rifleHurt.power());
        assertEquals(2.5 / 3, captainHurt.meanHealth());
        assertEquals(.5, captainHurt.minHealth());
    }

    @Test void damageAndKnownDeathsDoNotCountTwice() {
        assertEquals(5, estimate(7, 5, 48, false).power());
        assertEquals(4.5, estimate(7, 5, 60, false).power());
        assertEquals(5, estimate(7, 5, 0, false).power());
        assertEquals(0, estimate(7, 1, 200, false).power());
        assertEquals(6, estimate(0, 6, 0, false).power());
        assertEquals(.5, estimate(7, 7, 10, true).power());
        assertEquals(0, estimate(1, 0, 0, true).power());
    }

    @Test void malformedSamplesCannotMasqueradeAsCasualties() {
        assertThrows(IllegalArgumentException.class, () -> measure(2, List.of(CAPTAIN), true, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> squad(1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> estimate(7, 3, Double.NaN, false));
    }
}
