package com.example.tacztactical.runtime;

import com.example.tacztactical.integration.animation.GunnerAnimation;
import net.minecraft.world.entity.EntityDimensions;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static com.example.tacztactical.runtime.OpenPronePolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class OpenPronePolicyTest {
    @Test void openGroundAdmitsAimAndStandbyButNotOtherWork() {
        assertTrue(candidate(OPEN, Intent.AIM, false, true, false, true, 0));
        assertTrue(candidate(OPEN, Intent.STANDBY, false, true, false, true, .0001));
        assertFalse(candidate(OPEN, Intent.OTHER, false, true, false, true, 0));
        assertTrue(safe(true, true, true, true));
    }

    @Test void terrainClassificationNeverOverridesRealCoverOrBlockedLowSight() {
        assertFalse(candidate(OPEN, Intent.AIM, true, true, false, true, 0));
        assertFalse(candidate(CLOSE, Intent.AIM, false, true, false, true, 0));
        assertFalse(candidate(CLOSE, Intent.STANDBY, false, true, false, true, 0));
        assertTrue(candidate(BROKEN, Intent.AIM, false, true, false, true, 0),
                "broad broken-terrain sample defers to per-gunner clear() geometry");
        assertTrue(candidate(BROKEN, Intent.STANDBY, false, true, false, true, 0));
        assertFalse(candidate(BROKEN, Intent.AIM, true, true, false, true, 0), "real cover ownership");
        assertFalse(safe(false, true, true, true), "indoors");
        assertFalse(safe(true, false, true, true), "ledge");
        assertFalse(safe(true, true, false, true), "wall or liquid");
        assertFalse(safe(true, true, true, false), "blocked low muzzle");
    }

    @Test void notDuringJumpRunWindupNavigationOrDrift() {
        for (Intent task : new Intent[] {Intent.AIM, Intent.STANDBY}) {
            assertFalse(candidate(OPEN, task, false, false, false, true, 0));
            assertFalse(candidate(OPEN, task, false, true, true, true, 0));
            assertFalse(candidate(OPEN, task, false, true, false, false, 0));
            assertFalse(candidate(OPEN, task, false, true, false, true, .0009));
            assertFalse(candidate(OPEN, task, false, true, false, true, Double.NaN));
        }
    }

    @Test void stableOnlyAfterThreeSeparateTicksAndResetsImmediately() {
        int one = settled(0, 42, true);
        assertEquals(1, one);
        assertEquals(one, settled(one, 0, true));
        int two = settled(one, 1, true);
        assertTrue(two < SETTLE_TICKS);
        int ready = settled(two, 1, true);
        assertEquals(3, ready);
        assertEquals(ready, settled(ready, 1, true));
        assertEquals(0, settled(ready, 1, false));
        assertEquals(1, settled(ready, 2, true));
        assertEquals(1, settled(ready, -8, true));
    }

    @Test void realMinecraftDimensionsLowerEyeAndFrontalAreaAtConstantWidth() {
        EntityDimensions normal = EntityDimensions.scalable(.6f, 1.95f).withEyeHeight(1.62f);
        EntityDimensions low = OpenProne.lower(normal, 1f);
        assertEquals(.45f, low.eyeHeight());
        assertEquals(.60f, low.height());
        assertTrue(low.eyeHeight() < normal.eyeHeight() && low.eyeHeight() < low.height());
        assertEquals(normal.width(), low.width());
        assertTrue(low.width() * low.height() < normal.width() * normal.height() / 2);
        assertEquals(.9f, OpenProne.lower(normal.scale(2), 2).eyeHeight());
        assertEquals(1.95f, normal.height(), "standing source stays intact for restoration");
    }

    @Test void animationRemainsLowThroughStandbyAimAndShotThenRecovers() {
        var timeline = new GunnerAnimation();
        var center = GunnerAnimation.Side.CENTER;
        var idle = timeline.update(10, GunnerAnimation.Intent.IDLE, true, center, false);
        assertTrue(GunnerAnimation.sample(idle, 10).prone());
        timeline.update(11, GunnerAnimation.Intent.CONFIRM, true, center, false);
        assertTrue(GunnerAnimation.sample(timeline.shot(12), 12).prone());
        var standing = timeline.update(13, GunnerAnimation.Intent.IDLE, false, center, false);
        assertFalse(GunnerAnimation.sample(standing, 13).prone());
    }
}
