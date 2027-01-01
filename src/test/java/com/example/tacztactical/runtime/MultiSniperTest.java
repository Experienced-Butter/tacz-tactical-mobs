package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.runtime.SniperCoordinator.Peer;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MultiSniperTest {
    private static final double EYE = 1.65;
    private static final Vec3 TARGET = new Vec3(.5, EYE, 40.5);
    private static Vec3 at(int x, int z) { return new Vec3(x + .5, 0, z + .5); }
    private static Peer fixed(int x) { return new Peer(at(x, 0), null, 0, false); }
    private static SniperCoordinator view(Peer... peers) { return new SniperCoordinator(List.of(peers)); }
    private static double sector(SniperCoordinator team, Vec3 feet) {
        return team.sector(feet.add(0, EYE, 0), TARGET, EYE);
    }
    private static Encounter team() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 3);
        e.target = new UUID(1, 9);
        return e;
    }
    private static Encounter.Member join(Encounter e) {
        return e.add(new UUID(0, e.members.size() + 1), Role.SNIPER);
    }
    private static boolean waitFor(Encounter team, Encounter.Member shooter, long tick, boolean last) {
        return shooter.sniper.volley.defer(team, shooter, tick, last, id -> true);
    }

    @Test void laterSurveyRejectsClaimAndSharedHideAndChoosesOtherFlank() {
        var first = new Peer(at(-8, 0), at(-3, 0), 100, false);
        var team = view(first);
        assertTrue(team.conflicts(first.feet(), TARGET, EYE));
        assertTrue(team.conflicts(first.destination(), TARGET, EYE));
        assertTrue(team.conflicts(at(-1, 0), TARGET, EYE));
        assertTrue(team.conflicts(at(-2, 1), TARGET, EYE));
        var options = List.of(at(-3, 0), at(0, 0), at(5, 0));
        assertEquals(at(5, 0), options.stream().filter(b -> !team.conflicts(b, TARGET, EYE))
                .max(Comparator.comparingDouble(b -> sector(team, b))).orElseThrow());
        assertFalse(view(fixed(-8)).conflicts(first.destination(), TARGET, EYE));
    }

    @Test void protectsBothDirectionsOfTheLaneAndAccountsForHeight() {
        var team = view(fixed(0));
        assertTrue(team.conflicts(at(0, 7), TARGET, EYE));
        assertTrue(team.conflicts(at(0, -7), TARGET, EYE));
        assertFalse(team.conflicts(at(0, -7).add(0, 4, 0), TARGET, EYE));
        assertFalse(team.conflicts(at(4, -7), TARGET, EYE));
        assertTrue(view(new Peer(at(5, 0), at(0, 0), 20, false)).conflicts(at(0, 7), TARGET, EYE));
    }

    @Test void sectorRewardsDifferentBearingsNotMerelyDifferentRanges() {
        var team = view(fixed(0));
        assertEquals(0, sector(team, at(0, -6)), 1e-8);
        assertTrue(sector(team, at(0, -6).add(0, 3, 0)) > 0);
        assertTrue(sector(team, at(6, 0)) > sector(team, at(3, 0)));
        assertEquals(6, sector(team, at(16, 0)));
        assertTrue(sector(view(fixed(-7)), at(4, 0)) > sector(view(fixed(-7)), at(-4, 0)));
    }

    @Test void thirdSniperSeparatesFromBothIndependentOfIterationOrder() {
        var team = view(fixed(7), fixed(-7));
        assertTrue(team.conflicts(at(-7, 0), TARGET, EYE));
        assertTrue(team.conflicts(at(7, 0), TARGET, EYE));
        assertFalse(team.conflicts(at(0, 0), TARGET, EYE));
        assertTrue(sector(team, at(0, 0)) > sector(team, at(4, 0)));
        assertEquals(sector(team, at(4, 0)), sector(view(fixed(-7), fixed(7)), at(4, 0)));
    }

    @Test void simultaneousSurveysStaggerButBlindOrPressuredSniperCanMove() {
        var moving = view(new Peer(at(0, 0), at(5, 0), 100, false));
        assertFalse(view(fixed(0)).holdPosition(true, false, 100));
        assertTrue(moving.holdPosition(false, false, 100));
        assertTrue(moving.holdPosition(false, false, 107));
        assertFalse(moving.holdPosition(false, false, 108));
        assertTrue(moving.holdPosition(true, false, 120));
        assertFalse(moving.holdPosition(true, true, 101));
        assertFalse(moving.holdPosition(false, true, 101));
    }

    @Test void woundedPeerReleasesRouteButNotTheirBodyAndReloadGetsCoverNotALock() {
        var wounded = view(Peer.observed(at(-5, 0), at(0, 0), 10, true, true));
        assertTrue(wounded.conflicts(at(-5, 0), TARGET, EYE));
        assertFalse(wounded.conflicts(at(0, 0), TARGET, EYE));
        assertFalse(wounded.holdPosition(true, false, 10));
        var reload = view(Peer.observed(at(-5, 0), at(0, 0), 10, true, false));
        assertFalse(reload.conflicts(at(0, 0), TARGET, EYE));
        assertTrue(reload.holdPosition(true, false, 10));
        assertFalse(reload.holdPosition(false, false, 10));
        assertFalse(reload.holdPosition(true, true, 10));
    }

    @Test void onlyConfirmedShotStaggersSameTargetAndEitherPartnerCanLead() {
        var e = team();
        var a = join(e);
        var b = join(e);
        a.sniper.volley.afterAttempt(e.target, 100, false, 1, 1);
        assertFalse(waitFor(e, b, 100, false));
        b.sniper.volley.afterAttempt(e.target, 100, false, 0, 1);
        assertTrue(waitFor(e, a, 100, false));
        assertTrue(waitFor(e, a, 105, false));
        assertFalse(waitFor(e, a, 106, false));
        a.sniper.volley.afterAttempt(e.target, 106, false, 1, 2);
        assertTrue(waitFor(e, b, 107, false));
        e.target = UUID.randomUUID();
        assertFalse(waitFor(e, b, 107, false));
        assertEquals(0, a.shots + b.shots);
    }

    @Test void onlyPairedLastRoundsExtendGapAndNeverMutateReloadState() {
        var e = team();
        var a = join(e);
        var b = join(e);
        a.sniper.volley.afterAttempt(e.target, 50, true, 4, 5);
        a.reloadStarted = 51;
        assertFalse(waitFor(e, b, 56, false));
        assertTrue(waitFor(e, b, 56, true));
        assertTrue(waitFor(e, b, 65, true));
        assertFalse(waitFor(e, b, 66, true));
        assertEquals(51, a.reloadStarted);
        assertEquals(-1, b.reloadStarted);
        assertTrue(SniperPositioner.canAim(e, b, true, true, 66));
    }

    @Test void threeShootersCannotExtendAWaitForever() {
        var e = team();
        var a = join(e);
        var b = join(e);
        var c = join(e);
        a.sniper.volley.afterAttempt(e.target, 20, false, 0, 1);
        assertTrue(waitFor(e, c, 20, true));
        b.sniper.volley.afterAttempt(e.target, 26, true, 4, 5);
        assertTrue(waitFor(e, c, 35, true));
        assertFalse(waitFor(e, c, 36, true));
        assertTrue(e.maneuverRoster().isEmpty());
    }

    @Test void noPhantomTurnFromDeadMissingEmptyBlindOrOtherRoles() {
        var e = team();
        var a = join(e);
        var b = join(e);
        var mg = e.add(UUID.randomUUID(), Role.MACHINE_GUNNER);
        mg.sniper.volley.afterAttempt(e.target, 99, false, 0, 1);
        assertFalse(SniperPositioner.canAim(e, a, false, true, 100));
        assertFalse(SniperPositioner.canAim(e, a, true, false, 100));
        assertFalse(waitFor(e, b, 100, true));
        a.sniper.volley.afterAttempt(e.target, 100, false, 0, 1);
        assertFalse(waitFor(e, b, 99, false));
        assertFalse(b.sniper.volley.defer(e, b, 101, false, id -> !a.id.equals(id)));
        a.missingSince = 101;
        assertFalse(waitFor(e, b, 101, false));
        e.members.remove(a.id);
        assertFalse(waitFor(e, b, 101, false));
        assertTrue(SniperPositioner.canAim(e, b, true, true, 101));
    }

    @Test void identicalMemberAndTargetIdsInTwoEncountersCannotLeakTurns() {
        var red = team();
        var blue = team();
        var first = join(red);
        var second = join(red);
        assertEquals(first.id, join(blue).id);
        var other = join(blue);
        assertEquals(second.id, other.id);
        assertEquals(red.target, blue.target);
        first.sniper.volley.afterAttempt(red.target, 100, false, 2, 3);
        assertTrue(waitFor(red, second, 101, false));
        assertFalse(waitFor(blue, other, 101, false));
    }

    @Test void singleMarksmanGetsUnmodifiedScoreNoVetoAndNoSelfDelay() {
        var e = team();
        var a = join(e);
        a.sniper.volley.afterAttempt(e.target, 10, true, 3, 4);
        assertFalse(waitFor(e, a, 10, true));
        assertFalse(view().holdPosition(true, false, 10));
        assertFalse(view().conflicts(at(0, 0), TARGET, EYE));
        assertEquals(103, SniperPositioner.score(true, 4, 36, 36, 36, 3, 0, 4, false)
                + sector(view(), at(5, 0)));
    }
}
