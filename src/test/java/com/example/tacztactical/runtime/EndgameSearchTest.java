package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EndgameSearchTest {
    private static Encounter side(Vec3 spawn) {
        var id = UUID.randomUUID();
        return new Encounter(id, spawn, 12, id, new Encounter(id, spawn, 12).doctrine, true);
    }

    private final Encounter blue = side(new Vec3(27.5, 67, -29.5));
    private final Encounter red = side(new Vec3(-19.5, 67, -18.5));
    private final StalemateBreaker b = blue.breaker;
    private final EndgameSearch search = b.search;
    private final Vec3 seen = new Vec3(-29.5, 68, -3.45);
    private final Encounter.Member s1 = add(blue, Role.SNIPER), s2 = add(blue, Role.SNIPER);
    private final Encounter.Member rifle = add(blue, Role.RIFLEMAN);

    EndgameSearchTest() {
        blue.rival = red.id;
        red.rival = blue.id;
        add(red, Role.CAPTAIN);
        add(red, Role.RIFLEMAN);
        add(red, Role.SNIPER);
    }

    private static Encounter.Member add(Encounter e, Role role) {
        var m = e.add(UUID.randomUUID(), role);
        m.needsDraw = false;
        return m;
    }

    @Test void r97NoFocusGetsAForwardLandingAtTwoHundredWithoutCreatingSight() {
        for (int t = 1; t <= 200; t++) {
            search.observe(blue, t);
            for (var m : blue.members.values()) b.sample(m.id, blue.anchor, 24, 0);
            assertEquals(t == 200, b.due(t, true));
        }
        assertTrue(GunnerBrain.needsSearch(blue, rifle, false, 200));
        assertEquals(rifle.id, StalemateBreaker.choose(blue, null, 1, false, m -> true));
        var lead = search.lead(blue, red, 200);
        assertEquals("DEPLOYMENT", lead.source());
        assertEquals(red.anchor, lead.point());
        var g = StalemateBreaker.landings(blue.anchor, lead.point()).getFirst();
        assertTrue(g.forward() > 5);
        assertTrue(g.distance() >= 5 + CheckedWalk.ARRIVAL_RADIUS);
        assertEquals(200, b.idleTicks()); // planning is not movement
        var at = new Vec3(g.x() + .5, 67, g.z() + .5);
        assertEquals("arrived", b.arrived(rifle.id, blue.anchor, at, lead.point(), 201));
        assertFalse(b.permitsRefuge(blue, rifle, null, blue.anchor, 201));
        b.sample(rifle.id, at, 18, 0);
        assertFalse(b.due(201, true));
        assertEquals(0, b.idleTicks());
        assertNull(blue.target);
        assertNull(blue.lastSeen);
        assertNull(rifle.sight);
        assertNull(SniperPositioner.report(blue, 201));
    }

    @Test void realContactWinsThenHistorySurvivesFocusClearWithoutRenewal() {
        blue.target = UUID.randomUUID();
        blue.lastSeen = seen;
        blue.seenAt = 100;
        search.observe(blue, 100);
        assertEquals("REPORT", search.lead(blue, red, 180).source());
        assertEquals("RECENT", search.lead(blue, red, 380).source());
        assertEquals("HISTORY", search.lead(blue, red, 381).source());
        blue.target = null;
        blue.lastSeen = null;
        search.observe(blue, 1200);
        assertEquals(seen, search.lead(blue, red, 1300).point());
        assertEquals(red.anchor, search.lead(blue, red, 1301).point());
        assertNull(SniperPositioner.report(blue, 1300));
        assertEquals(100, blue.seenAt);
    }

    @Test void sectorIsNavigationOnlyAndNoOpponentOrEmptyRosterIsNotADeployment() {
        assertNull(search.lead(blue, null, 10));
        blue.seenAt = 20;
        blue.clue = seen;
        search.observe(blue, 19);
        assertEquals("DEPLOYMENT", search.lead(blue, red, 19).source());
        search.observe(blue, 20);
        assertEquals("SECTOR", search.lead(blue, red, 21).source());
        assertNull(SniperPositioner.report(blue, 21));
        red.members.clear();
        assertNull(search.lead(blue, red, 21));
        assertFalse(EndgameSearch.opponent(blue, null));
        assertFalse(EndgameSearch.opponent(blue, blue));
        search.reset();
        assertNull(search.lead(blue, null, 21));
    }

    @Test void movingRifleStillLeavesIndependentSniperSearchAndExtendedFlanks() {
        for (int t = 1; t <= 200; t++) {
            b.sample(rifle.id, blue.anchor.add(0, 0, t % 2), 18, 0);
            b.sample(s1.id, blue.anchor, 24, 0);
            search.observe(blue, t);
            assertFalse(b.due(t, true));
            assertEquals(t == 200, b.resting(s1.id));
            assertEquals(t == 200, search.cold(blue, t));
        }
        assertEquals(s1.id, StalemateBreaker.choose(blue, null, 0, true, m -> b.resting(m.id)));
        assertFalse(b.resting(rifle.id));
        assertEquals(0, b.idleTicks());
        boolean reachesRear = false;
        for (int leg = 0; leg < 6; leg++) {
            rifle.searchLeg = leg;
            var probe = search.sweep(blue, red, rifle, 200);
            if (probe != null && probe.point().subtract(seen).horizontalDistance() < 7) reachesRear = true;
        }
        assertTrue(reachesRear, "the old deployment-to-deployment circuit missed the red rear");
        assertNull(search.sweep(blue, red, rifle, 200));
        b.sample(s1.id, blue.anchor.add(.25, 0, 0), 24, 0);
        assertFalse(b.resting(s1.id));
    }

    @Test void sniperIsNotARegularMoverAndRotationSurvivesAStuckRifle() {
        assertFalse(StalemateBreaker.available(s1, true, false, 2));
        assertTrue(SniperPositioner.canScout(blue, s1, true, false, 2));
        assertFalse(SniperPositioner.canScout(blue, rifle, true, false, 2));
        assertEquals(s1.id, StalemateBreaker.choose(blue, rifle.id, 2, false, m -> true));
        blue.members.remove(rifle.id);
        assertEquals(s2.id, StalemateBreaker.choose(blue, s1.id, 1, false, m -> true));
        assertEquals(s1.id, StalemateBreaker.choose(blue, s2.id, 1, false, m -> true));
        assertFalse(SniperPositioner.canScout(blue, s1, true, true, 2));
        assertFalse(SniperPositioner.canScout(blue, s1, true, false, 0));
        s1.reloadStarted = 1;
        assertFalse(SniperPositioner.canScout(blue, s1, true, false, 2));
        s1.reloadStarted = -1;
        assertTrue(SniperPositioner.canScout(blue, s1, true, false, 2));
    }

    @Test void allCriticalCannotBeForcedAndDoesNotDisqualifyHealthyOpposition() {
        assertNull(StalemateBreaker.choose(red, null, 1, false, m -> m.role == Role.SNIPER
                ? SniperPositioner.canScout(red, m, false, false, 2) : StalemateBreaker.available(m, false, false, 30)));
        assertNotNull(search.lead(blue, red, 200));
        assertTrue(StalemateBreaker.available(rifle, true, false, 13));
        assertTrue(b.logDenial("no_eligible_gunner", 200));
        assertFalse(b.logDenial("no_eligible_gunner", 599));
        assertTrue(b.logDenial("no_eligible_gunner", 600));
        for (int t = 1; t <= 240; t++) assertEquals(t == 200 || t == 240, b.due(t, true));
    }

    @Test void noBlindLoopAtDeploymentAndNoInventedStepThroughWall() {
        var lead = search.lead(blue, red, 200);
        var alternate = EndgameSearch.approach(blue.anchor, red.anchor, lead, 0, 0);
        assertEquals("PERIMETER", alternate.source());
        assertNotEquals(alternate, EndgameSearch.approach(blue.anchor, red.anchor, lead, 0, 1));
        assertFalse(StalemateBreaker.landings(red.anchor, alternate.point()).isEmpty());
        var current = new EndgameSearch.Lead(seen, "REPORT");
        assertSame(current, EndgameSearch.approach(blue.anchor, seen, current, 0, 0));
        var from = BlockPos.containing(blue.anchor);
        var path = List.of(from.west(), from.west(2), from.west(3), from.west(4), from.west(5));
        assertTrue(CheckedWalk.validSteps(from, path.getLast(), 0, path.size(), path::get, p -> true, 9));
        assertFalse(CheckedWalk.validSteps(from, path.getLast(), 0, path.size(), path::get, p -> !p.equals(path.get(2)), 9));
    }
}
