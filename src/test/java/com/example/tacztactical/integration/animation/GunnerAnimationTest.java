package com.example.tacztactical.integration.animation;

import com.example.tacztactical.integration.animation.GunnerAnimation.Intent;
import com.example.tacztactical.integration.animation.GunnerAnimation.Phase;
import com.example.tacztactical.integration.animation.GunnerAnimation.Pose;
import com.example.tacztactical.integration.animation.GunnerAnimation.Snapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.example.tacztactical.integration.animation.GunnerAnimation.Side.*;
import static com.example.tacztactical.integration.animation.GunnerAnimation.sample;
import static org.junit.jupiter.api.Assertions.*;

class GunnerAnimationTest {
    private final GunnerAnimation animation = new GunnerAnimation();

    @Test
    void preAimIsHiddenAndHeartbeatsDoNotRestartIt() {
        animation.update(10, Intent.HIDDEN, false, LEFT, false);
        Snapshot heartbeat = animation.update(31, Intent.HIDDEN, false, LEFT, false);
        assertEquals(10, heartbeat.started());
        Pose pose = sample(heartbeat, 40);
        assertEquals(Phase.AIM_BEHIND_COVER, pose.phase());
        assertEquals(0, pose.exposure());
        assertEquals(1, pose.crouch());
        assertEquals(0.72f, pose.aim());
    }

    @Test
    void standingPeekEasesLeftAndConfirmationCannotGenerateAShot() {
        Snapshot peek = animation.update(10, Intent.PEEK, false, LEFT, false);
        assertEquals(Phase.PEEK_STAND, peek.phase());
        assertEquals(-0.5f, sample(peek, 12).lean());
        assertTrue(sample(peek, 12.5).exposure() > 0.5f);
        Snapshot confirm = animation.update(14, Intent.CONFIRM, false, LEFT, false);
        assertEquals(sample(peek, 14).aim(), sample(confirm, 14).aim());
        assertEquals(1, sample(confirm, 16).aim());
        assertEquals(0, sample(confirm, 16).recoil());
        assertEquals(0, confirm.shots());
    }

    @Test
    void proneUsesSixTicksAndLessKickWithoutStandingUp() {
        Snapshot peek = animation.update(1, Intent.PEEK, true, RIGHT, false);
        assertEquals(Phase.PEEK_PRONE, peek.phase());
        assertEquals(0.5f, sample(peek, 4).lean());
        assertEquals(1, sample(peek, 7).lean());
        Pose fired = sample(animation.shot(7), 7);
        assertTrue(fired.prone());
        assertEquals(0.65f, fired.recoil());
        assertEquals(0, fired.crouch());
    }

    @Test
    void eachPostFireRetriggersOnlyThePulse() {
        animation.update(0, Intent.CONFIRM, false, CENTER, false);
        Snapshot first = animation.shot(3);
        assertEquals(Phase.FIRE, sample(first, 3).phase());
        assertEquals(Phase.RECOIL, sample(first, 4).phase());
        assertTrue(sample(first, 4).recoil() > sample(first, 5).recoil());
        Snapshot second = animation.shot(5);
        assertEquals(1, sample(second, 5).recoil());
        assertEquals(0, second.started());
        assertEquals(3, animation.shot(5).shots());
        assertEquals(Phase.CONFIRM, sample(second, 8).phase());
        assertEquals(0, sample(second, 8).recoil());
    }

    @ParameterizedTest
    @EnumSource(value = Intent.class, names = {"BURST_END", "HURT", "CANCEL", "COVER_LOST"})
    void interruptionsRetreatFromPartialExposureEvenWithConcurrentReload(Intent interrupt) {
        Snapshot peek = animation.update(0, Intent.PEEK, false, LEFT, false);
        Snapshot retreat = animation.update(2, interrupt, false, RIGHT, true);
        assertEquals(Phase.WITHDRAW, retreat.phase());
        assertEquals(sample(peek, 2).lean(), sample(retreat, 2).lean());
        assertTrue(sample(retreat, 2.5).exposure() < 0.5f);
        assertEquals(0, sample(retreat, 5).exposure());
        assertEquals(2, animation.update(4, Intent.CONFIRM, false, RIGHT, false).started());
        assertEquals(Phase.WITHDRAW, animation.update(6, Intent.PEEK, false, LEFT, false).phase());
        assertEquals(Phase.RELOAD, animation.update(7, Intent.HIDDEN, false, LEFT, true).phase());
    }

    @Test
    void finalShotAndWithdrawalCommuteAndPreAimResumesContinuously() {
        GunnerAnimation other = new GunnerAnimation();
        animation.update(1, Intent.CONFIRM, true, RIGHT, false);
        other.update(1, Intent.CONFIRM, true, RIGHT, false);
        animation.shot(5);
        Snapshot retreat = animation.update(5, Intent.BURST_END, true, CENTER, false);
        other.update(5, Intent.BURST_END, true, CENTER, false);
        assertEquals(retreat, other.shot(5));
        assertEquals(Phase.WITHDRAW, sample(retreat, 5).phase());
        assertTrue(sample(retreat, 5.5).recoil() > 0);
        assertTrue(sample(retreat, 5.5).exposure() < 1);
        Snapshot hidden = animation.update(8, Intent.HIDDEN, true, LEFT, false);
        assertEquals(sample(retreat, 8).aim(), sample(hidden, 8).aim());
        assertTrue(sample(hidden, 8).prone());
    }

    @Test
    void authoritativeReloadSuppressesCosmeticFireAndIsNotTimedOutByTheSampler() {
        animation.shot(10);
        Snapshot reload = animation.update(10, Intent.PEEK, false, CENTER, true);
        assertEquals(Phase.RELOAD, sample(reload, 10).phase());
        assertEquals(0, sample(reload, 11).recoil());
        assertEquals(1, sample(reload, 25).reload());
        assertEquals(Phase.IDLE, animation.update(26, Intent.IDLE, false, CENTER, false).phase());
    }

    @Test
    void missingMalformedOrStaleSyncMeansPlainStandingHold() {
        Snapshot valid = animation.update(20, Intent.PEEK, true, RIGHT, false);
        assertSame(Pose.HOLD, sample(null, 20));
        assertSame(Pose.HOLD, sample(valid, Double.NaN));
        assertSame(Pose.HOLD, sample(valid, 17));
        assertSame(Pose.HOLD, sample(valid, 51));
        assertSame(Pose.HOLD, sample(new Snapshot(Phase.PEEK_STAND, 20, true, LEFT, 0, 0, -1, 0, 20), 20));
        assertSame(Pose.HOLD, sample(new Snapshot(Phase.CONFIRM, 20, false, LEFT, Float.NaN, 0, -1, 0, 20), 20));
        assertSame(Pose.HOLD, sample(new Snapshot(Phase.FIRE, 20, false, LEFT, 0, 0, 20, 1, 20), 20));
        assertFalse(Pose.HOLD.prone());
        assertSame(valid, animation.shot(19));
        assertSame(valid, animation.update(19, Intent.CANCEL, true, RIGHT, false));
    }
}
