package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.ShortRangePolicy;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.Authority.*;
import static com.example.tacztactical.runtime.SupportWindow.State.*;
import static com.example.tacztactical.runtime.SupportWindow.Verdict.*;
import static org.junit.jupiter.api.Assertions.*;

class EffectiveSupportTest {
    private final UUID captain = UUID.randomUUID(), focus = UUID.randomUUID(), rifle = UUID.randomUUID();
    private final Set<UUID> roster = Set.of(captain, rifle);
    private final Object hand = new Object();
    private final SupportWindow window = new SupportWindow();
    private final int grace = SupportWindow.GRACE;

    private Map<UUID, SupportWindow.Sample> gun(SupportWindow.State state) {
        return Map.of(rifle, new SupportWindow.Sample("rifle", hand, state));
    }

    private SupportWindow.Verdict at(long now, SupportWindow.State state) {
        return window.sample(now, captain, focus, roster, () -> gun(state));
    }

    @Test void blockedGunExpiresAndOnlyNewDeliveryRestartsGrace() {
        for (int t = 0; t < grace; t++) assertEquals(GRACE, at(t, BLOCKED));
        assertEquals(EXPIRED, at(grace, BLOCKED));
        assertEquals(EXPIRED, at(grace + 1, BUSY));
        assertEquals(SupportWindow.Verdict.LANE, at(grace + 2, SupportWindow.State.LANE));
        assertEquals(GRACE, at(grace + 3, BUSY));
        for (int t = grace + 4; t < 2 * grace + 2; t++) assertEquals(GRACE, at(t, BLOCKED));
        assertEquals(EXPIRED, at(2 * grace + 2, BLOCKED));
    }

    @Test void aShotRenewsOnlyItsOwnHandAndFocusAndNeverSplitsThisTick() {
        for (int t = 0; t <= grace; t++) at(t, BLOCKED);
        window.fired(grace, UUID.randomUUID(), rifle, hand);
        window.fired(grace, focus, rifle, new Object());
        window.fired(grace, focus, captain, hand);
        assertEquals(EXPIRED, at(grace + 1, BLOCKED));
        window.fired(grace + 1, focus, rifle, hand);
        assertEquals(EXPIRED, window.sample(grace + 1, captain, focus, roster, () -> fail("second sweep")));
        for (int t = grace + 2; t <= 2 * grace; t++) assertEquals(RECENT_SHOT, at(t, BLOCKED));
        assertEquals(EXPIRED, at(2 * grace + 1, BLOCKED));
    }

    @Test void lossOfContinuityOrIdentityInvalidatesBothPositiveAndNegativeHistory() {
        for (int t = 0; t <= grace; t++) at(t, BLOCKED);
        assertEquals(EXPIRED, window.verdict());
        assertEquals(GRACE, window.sample(grace, captain, UUID.randomUUID(), roster, () -> gun(BLOCKED)));
        assertEquals(GRACE, at(grace + 1, BLOCKED));
        window.fired(grace + 1, focus, rifle, hand);
        assertEquals(GRACE, window.sample(grace + 2, captain, focus, roster,
                () -> Map.of(rifle, new SupportWindow.Sample("rifle", new Object(), BLOCKED))));
        assertEquals(GRACE, at(grace + 3, BLOCKED));
        window.fired(grace + 3, focus, rifle, hand);
        assertEquals(NONE, window.sample(grace + 3, captain, focus, Set.of(captain), () -> gun(BLOCKED)));
        assertEquals(GRACE, at(grace + 4, BLOCKED));
        assertEquals(GRACE, at(4 * grace, BLOCKED));
    }

    @Test void unknownOrUnloadedEvidenceCannotRenewSupportForever() {
        assertEquals(GRACE, at(0, UNKNOWN));
        for (int t = 1; t < grace; t++) assertEquals(GRACE, at(t, UNKNOWN));
        assertEquals(EXPIRED, at(grace, UNKNOWN));
        assertEquals(SupportWindow.Verdict.LANE, at(grace + 1, SupportWindow.State.LANE));
        assertEquals(GRACE, at(grace + 2, UNKNOWN));
        for (int t = grace + 3; t < 2 * grace + 1; t++) assertEquals(GRACE, at(t, UNKNOWN));
        assertEquals(EXPIRED, at(2 * grace + 1, UNKNOWN));
    }

    @Test void emptyReloadCanBridgeBrieflyButNeitherBootstrapNorRefresh() {
        assertEquals(NONE, at(0, EMPTY_RELOAD));
        assertEquals(SupportWindow.Verdict.LANE, at(1, SupportWindow.State.LANE));
        for (int t = 2; t <= grace; t++) assertEquals(GRACE, at(t, EMPTY_RELOAD));
        assertEquals(EXPIRED, at(grace + 1, EMPTY_RELOAD));
    }

    @Test void realOwnerBoundaryKeepsThePlanAndHandsOffOnlyLocalActions() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        e.add(captain, CAPTAIN);
        var supporter = e.add(rifle, RIFLEMAN);
        var m = e.add(UUID.randomUUID(), ASSAULTER);
        e.captain = captain;
        e.target = focus;
        e.lastSeen = new Vec3(30, 4, 15);
        for (int t = 0; t <= grace; t++) {
            e.seenAt = t;
            var owner = e.shortRange.owner(e, m, t, true, true, false, false, point -> {
                assertEquals(new Vec3(30, 5, 15), point);
                return gun(BLOCKED);
            });
            assertEquals(t < grace ? SUPPORTED : LOCAL, owner);
        }
        assertEquals(SUPPORTED, e.shortRange.owner(e, m, grace, true, true, false, true, p -> fail()));
        assertEquals(ShortRangePolicy.Approach.BRAKE, ShortRangePolicy.approach(grace, grace, true,
                12.5, new EngagementBand(8, 12), .4));
        assertTrue(ShortRangeCombat.reloadStep(m, e.shortRange.owner(e, m, grace, true, true, false, false,
                p -> fail()), true, true, () -> {}, () -> true));
        e.shortRange.fired(e, supporter, focus, hand, grace);
        assertEquals(SUPPORTED, e.shortRange.owner(e, m, grace + 1, true, true, false, false, p -> gun(BUSY)));
        assertEquals(DEFER, e.shortRange.owner(e, m, grace + 2, true, true, true, false, p -> fail("formal plan")));
        assertEquals(captain, e.captain);
        assertEquals(focus, e.target);
        assertEquals(0, supporter.shots);
    }

    @Test void noReportOrLockNeverProbesAnUnseenCandidate() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var m = e.add(UUID.randomUUID(), ASSAULTER);
        e.captain = captain;
        e.target = focus;
        e.lastSeen = null;
        e.clue = new Vec3(1, 1, 1);
        assertEquals(LOCAL, e.shortRange.owner(e, m, 4, true, true, false, false, p -> fail("sector")));
        e.target = null;
        e.lastSeen = Vec3.ZERO;
        assertEquals(LOCAL, e.shortRange.owner(e, m, 5, true, true, false, false, p -> fail("old lock")));
    }
}
