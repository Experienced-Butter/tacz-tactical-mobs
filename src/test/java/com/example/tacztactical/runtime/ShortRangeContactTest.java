package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.runtime.ShortRangeCombat.Contact;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.example.tacztactical.core.Role.ASSAULTER;
import static com.example.tacztactical.core.team.ShortRangePolicy.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.Approach.*;
import static org.junit.jupiter.api.Assertions.*;

class ShortRangeContactTest {
    private static final EngagementBand BAND = new EngagementBand(8, 12);

    @Test void newestObservationWinsButAClueCannotReplaceASighting() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var m = e.add(UUID.randomUUID(), ASSAULTER);
        e.engage(UUID.randomUUID(), 90);
        m.sight = new Vec3(25, 1, 0);
        m.sightAt = 98;
        e.lastSeen = new Vec3(24, 0, 2);
        e.seenAt = 99;
        assertEquals(e.lastSeen.add(0, 1, 0), ShortRangeCombat.contact(e, m, 100).point());
        e.seenAt = 98;
        assertSame(m.sight, ShortRangeCombat.contact(e, m, 100).point());
        e.seenAt = 101;
        assertSame(m.sight, ShortRangeCombat.contact(e, m, 100).point());
        e.lastSeen = null;
        e.clue = new Vec3(3, 0, 0);
        e.seenAt = 100;
        assertSame(m.sight, ShortRangeCombat.contact(e, m, 100).point());
        assertFalse(ShortRangeCombat.contact(e, m, 109).current(109));
    }

    @Test void nearbyRunnerBeatsDistantFocusWithoutChangingTheSquadLock() {
        var feet = new Vec3(22.51, 62, 70.81);
        var e = new Encounter(UUID.randomUUID(), feet, 1);
        var m = e.add(UUID.randomUUID(), ASSAULTER);
        var lock = UUID.randomUUID();
        e.engage(lock, 90);
        e.seenAt = m.sightAt = 100;
        e.lastSeen = feet.add(0, 0, 20.09);
        m.sight = e.lastSeen.add(0, 1, 0);
        var focus = ShortRangeCombat.contact(e, m, 100);
        var runner = new Contact(new Vec3(18.67, 63, 74.18), true, 100, false);
        var closest = ShortRangeCombat.nearest(feet, focus, runner, 100);
        assertSame(runner, closest);
        assertFalse(closest.primary());
        assertEquals(BRAKE, approach(100, closest.seenAt(), true,
                closest.point().subtract(feet).horizontalDistance(), BAND, .414));
        assertEquals(lock, e.target);
        assertSame(focus.point(), m.sight);
        assertSame(focus, ShortRangeCombat.nearest(feet, focus, new Contact(feet, true, 89, false), 100));
        assertSame(focus, ShortRangeCombat.nearest(feet, focus, new Contact(feet, false, 100, false), 100));
    }

    @Test void brakesBeforeEntryAndResumesWithoutAnOutsideDeadZone() {
        assertEquals(RUN, approach(100, 100, true, 13, BAND, .414));
        assertEquals(BRAKE, approach(100, 100, true, 12.8, BAND, .414));
        assertEquals(RUN, approach(100, 100, true, 12.1, BAND, 0));
        assertEquals(BRAKE, approach(100, 100, true, 12, BAND, 0));
        assertEquals(BRAKE, approach(100, 100, true, 0, BAND, 0));
        assertEquals(BRAKE, approach(100, 90, true, 16, BAND, 0));
        assertEquals(RUN, approach(100, 90, true, 20, BAND, .4));
        assertEquals(STALE, approach(100, 89, true, 20, BAND, .4));
        assertEquals(STALE, approach(100, 101, true, 20, BAND, .4));
        assertEquals(STALE, approach(100, 100, false, 20, BAND, .4));
        assertEquals(STALE, approach(100, 100, true, Double.NaN, BAND, 0));
    }

    @Test void rechecksRemainingLegRatherThanTheOriginalDirectionOrFireCooldown() {
        assertTrue(safeLeg(0, 20, 1, 12, .414));
        assertTrue(safeLeg(0, -20, 1, -12, .414));
        assertFalse(safeLeg(0, -20, 1, 12, .414));
        assertFalse(safeLeg(0, 13, 0, 14, .414));
        assertFalse(safeLeg(0, 13, 0, 12.3, .414));
        assertFalse(safeLeg(0, 13, 0, 0, 0));
        assertFalse(safeLeg(0, 30, 0, Double.NaN, .4));
    }

    @Test void twoRunnersWithDelayedReportsBrakeBeforeMeetingEvenBetweenOrders() {
        double red = 55.27, blue = 96.48, seenRed = red, seenBlue = blue;
        int seenAt = 0;
        for (int tick = 0; tick < 80; tick++) {
            if (tick % 6 == 0) {
                seenAt = tick;
                seenRed = red;
                seenBlue = blue;
            }
            if (approach(tick, seenAt, true, seenBlue - red, BAND, .414) == RUN) red += .414;
            if (approach(tick, seenAt, true, blue - seenRed, BAND, .414) == RUN) blue -= .414;
            assertTrue(blue - red >= BAND.outer());
        }
        assertTrue(blue - red < 13, "safe contact must still close distance");
    }

    @Test void handoffStopsOnlyOurRouteAndReloadFollowsTodaysAuthority() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var m = e.add(UUID.randomUUID(), ASSAULTER);
        var stops = new AtomicInteger();
        m.shortMode = Mode.ADVANCE;
        m.nextMove = 112;
        assertFalse(ShortRangeCombat.handoff(m, false, () -> fail("replacement route")));
        assertEquals(112, m.nextMove);
        assertEquals(Mode.TEAM, m.shortMode);
        m.shortMode = Mode.ADVANCE;
        assertFalse(ShortRangeCombat.handoff(m, true, stops::incrementAndGet));
        assertEquals(0, m.nextMove);
        assertEquals(1, stops.get());
        for (var owner : new Authority[]{Authority.DEFER, Authority.SUPPORTED}) {
            assertFalse(ShortRangeCombat.reloadStep(m, owner, true, true, () -> fail("stop"), () -> fail("request")));
        }
        assertFalse(ShortRangeCombat.reloadStep(m, Authority.LOCAL, true, true, stops::incrementAndGet, () -> false));
        assertEquals(2, stops.get());
        m.reloadStarted = 111;
        assertTrue(ShortRangeCombat.reloadStep(m, Authority.LOCAL, true, false, stops::incrementAndGet, () -> fail("restart")));
        assertEquals(3, stops.get());
    }
}
