package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.conflict.ForceBalancePolicy;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.conflict.ForceBalancePolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

class ForceWithdrawalRuntimeTest {
    private static Encounter squad(int alive, boolean arena) {
        var id = UUID.randomUUID();
        var e = new Encounter(id, Vec3.ZERO, 7, id, TacticalDoctrine.defaultDoctrine(), arena);
        e.add(UUID.randomUUID(), CAPTAIN);
        while (e.members.size() < alive) e.add(UUID.randomUUID(), RIFLEMAN);
        return e;
    }

    private static ForceBalancePolicy.Enemy enemy(Encounter e, int alive) {
        return ForceBalancePolicy.estimate(e.enemyInitialSize, alive, e.inflictedDamage, e.playerMode());
    }

    private static SquadTactics.Review breached(Encounter e, double health) {
        e.lastSeen = e.anchor.add(2, 0, 0);
        e.seenAt = 99;
        e.threatUntil = 120;
        var review = SquadTactics.review(e, 100, true, m -> health);
        assertTrue(review.breach());
        assertTrue(review.snapshot().underFire());
        return review;
    }

    @Test void anchorBreachAndSpecialistLossCannotOutvoteSuperiorNumbersAndHealth() {
        var blue = squad(2, false);
        for (int alive : new int[]{3, 4}) {
            var red = squad(alive, false);
            red.oppose(blue, blue.captain, 90);
            red.lostSpecialist = true;
            TacticalEvents.creditDamage(red, blue, blue.captain, 18);
            var review = breached(red, alive == 3 ? .97 : .85);
            assertEquals(7 - alive, review.own().losses());
            assertEquals(1.25, enemy(red, 2).power());
            assertEquals(HOLD, review.recommend(enemy(red, 2), true).decision());
        }
    }

    @Test void roundEightZeroLossBreachDoesNotCauseAWithdrawal() {
        var red = squad(7, true);
        red.beginForceEstimate(UUID.randomUUID(), 7);
        var review = breached(red, 1);
        assertEquals(0, review.own().losses());
        assertEquals(HOLD, review.recommend(enemy(red, 7), true).decision());
        assertEquals(HOLD, review.recommend(enemy(red, 6), true).decision());
        assertFalse(red.withdrawing());
    }

    @Test void damageCanCancelAProposalButNotAnActiveWithdrawal() {
        var red = squad(3, false);
        var blue = squad(6, false);
        red.oppose(blue, blue.captain, 80);
        assertEquals(6, red.enemyInitialSize);
        var review = breached(red, 1);
        assertEquals("force_ratio", review.recommend(enemy(red, 6), true).reason());
        assertEquals(LAST_STAND, review.recommend(enemy(red, 6), false).decision());
        TacticalEvents.creditDamage(red, blue, blue.captain, 12);
        assertEquals(HOLD, review.recommend(enemy(red, 6), true).decision());
        red.state = CombatState.WITHDRAWING;
        red.command = new CommandState(OrderType.WITHDRAW_TEAM, 100, 100, 420);
        red.rear = new Vec3(-14, 0, 0);
        red.withdrawUntil = 420;
        red.members.remove(red.captain);
        red.captain = null;
        var active = SquadTactics.review(red, 140, false, m -> 1);
        assertEquals(WITHDRAW_TEAM, active.recommend(enemy(red, 1), true).decision());
        assertFalse(SquadTactics.rotate(red, 140, active.snapshot()));
        assertEquals(420, red.command.expiresTick());
        assertTrue(SquadTactics.disengaged(red, 140));
    }

    @Test void onlyACompleteSampleAndALiveLeaderMayAuthorizeANewOrder() {
        var e = squad(6, false);
        e.engage(UUID.randomUUID(), 80);
        assertNull(SquadTactics.review(e, 100, true, m -> m.role == CAPTAIN ? .1 : -1));
        var disabled = SquadTactics.review(e, 100, true, m -> .3);
        assertEquals(6, disabled.snapshot().critical());
        assertEquals("all_disabled", disabled.recommend(enemy(e, 1), true).reason());
        var dead = SquadTactics.review(e, 100, false, m -> .1);
        assertEquals(HOLD, dead.recommend(enemy(e, 1), true).decision());
    }

    @Test void aRivalLockSurvivesRetargetingButNotANewFightOrPatrol() {
        var red = squad(4, false);
        var blue = squad(5, false);
        var third = squad(2, false);
        red.oppose(blue, blue.captain, 10);
        TacticalEvents.creditDamage(red, blue, blue.captain, 6);
        var other = blue.members.keySet().stream().skip(1).findFirst().orElseThrow();
        blue.members.remove(blue.captain);
        red.oppose(blue, other, 20);
        red.engage(other, 21);
        assertEquals(5, red.enemyInitialSize);
        assertEquals(6, red.inflictedDamage);
        red.oppose(third, third.captain, 30);
        assertEquals(2, red.enemyInitialSize);
        assertEquals(0, red.inflictedDamage);
        TacticalEvents.creditDamage(red, third, third.captain, 12);
        assertEquals(12, red.inflictedDamage);
        red.patrol();
        assertEquals(0, red.inflictedDamage);
        assertEquals(1, red.enemyInitialSize);
        assertTrue(red.playerMode());
    }

    @Test void environmentalFriendlyUnrelatedAndZeroDamageEarnNoCredit() {
        var red = squad(4, true);
        var blue = squad(3, true);
        var other = squad(2, true);
        red.rival = blue.id;
        blue.rival = red.id;
        red.beginForceEstimate(blue.id, 3);
        TacticalEvents.creditDamage(null, blue, blue.captain, 24);
        TacticalEvents.creditDamage(red, red, red.captain, 24);
        TacticalEvents.creditDamage(red, other, other.captain, 24);
        TacticalEvents.creditDamage(red, blue, other.captain, 24);
        TacticalEvents.creditDamage(red, blue, blue.captain, 0);
        TacticalEvents.creditDamage(red, blue, blue.captain, Double.NaN);
        assertEquals(0, red.inflictedDamage);
        assertEquals(3, enemy(red, 3).power());
        assertEquals(2, enemy(red, 2).power());
        TacticalEvents.creditDamage(red, blue, blue.captain, 5);
        TacticalEvents.creditDamage(red, blue, blue.captain, 7);
        assertEquals(12, red.inflictedDamage);
        assertEquals(0, red.confirmedHits);
        TacticalEvents.creditDamage(red, blue, blue.captain, 200);
        assertEquals(24, red.inflictedDamage);
        assertEquals(2, enemy(red, 2).power());
    }

    @Test void onlyTheActivePlayerIsEstimatedAndTheEstimateDoesNotFollowATargetSwitch() {
        var red = squad(4, false);
        var target = UUID.randomUUID();
        var bystander = UUID.randomUUID();
        red.engage(target, 10);
        TacticalEvents.creditDamage(red, null, bystander, 17);
        assertEquals(1, enemy(red, 1).power());
        TacticalEvents.creditDamage(red, null, target, 10);
        red.engage(target, 20);
        assertEquals(.5, enemy(red, 1).power());
        red.engage(bystander, 30);
        assertEquals(1, red.enemyInitialSize);
        assertEquals(1, enemy(red, 1).power());
        assertEquals(0, enemy(red, 0).power());
    }
}
