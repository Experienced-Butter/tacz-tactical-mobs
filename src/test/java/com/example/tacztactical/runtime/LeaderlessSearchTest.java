package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LeaderlessSearchTest {
    private final Set<Encounter.Member> lastStand = new HashSet<>();
    private final Encounter red = side(-19.5, -18.5), blue = side(27.5, -29.5);
    private final Encounter.Member rifle = add(red, Role.RIFLEMAN, true);
    private final Encounter.Member assault = add(blue, Role.ASSAULTER, true);
    private final Encounter.Member wounded = add(blue, Role.SHOTGUNNER, true);
    private final Encounter.Member healthy = add(blue, Role.SHOTGUNNER, false);

    LeaderlessSearchTest() {
        red.rival = blue.id;
        blue.rival = red.id;
        red.target = assault.id;
        blue.target = rifle.id;
        red.breaker.search.observe(red, 1);
        blue.breaker.search.observe(blue, 1);
    }

    private static Encounter side(double x, double z) {
        var id = UUID.randomUUID();
        var point = new Vec3(x, 67, z);
        return new Encounter(id, point, 12, id, new Encounter(id, point, 12).doctrine, true);
    }

    private Encounter.Member add(Encounter e, Role role, boolean critical) {
        var m = e.add(UUID.randomUUID(), role);
        m.needsDraw = false;
        if (critical) lastStand.add(m);
        return m;
    }

    private boolean ready(Encounter e, Encounter.Member m, long now) {
        return StalemateBreaker.coldWalker(e, m, now, !lastStand.contains(m), false, 6, lastStand::contains, false);
    }

    @Test void mirrorGapSelectsTheHealthyCloseGunAndLoneDefenderWithoutGrantingSight() {
        assertFalse(StalemateBreaker.available(healthy, true, false, 6));
        assertFalse(StalemateBreaker.available(rifle, false, false, 26));
        for (int tick = 1; tick <= 200; tick++) {
            assertEquals(tick == 200, red.breaker.due(tick, true));
            assertEquals(tick == 200, blue.breaker.due(tick, true));
        }
        assertEquals(healthy.id, StalemateBreaker.choose(blue, null, 1, false, m -> ready(blue, m, 200)));
        assertEquals(rifle.id, StalemateBreaker.choose(red, null, 1, false, m -> ready(red, m, 200)));
        var lead = blue.breaker.search.lead(blue, red, 200);
        assertEquals("DEPLOYMENT", lead.source());
        assertTrue(StalemateBreaker.landings(new Vec3(31.77, 65, -22.87), lead.point()).getFirst().forward() > 4);
        assertEquals(rifle.id, blue.target);
        assertNull(blue.lastSeen);
        assertNull(healthy.sight);
        assertNull(SniperPositioner.report(blue, 200));
    }

    @Test void onlyLastStandsMayRotateWhenAllAreWoundedOnBothSides() {
        blue.members.remove(healthy.id);
        assertFalse(ready(red, rifle, 199));
        assertTrue(ready(red, rifle, 200));
        assertEquals(wounded.id, StalemateBreaker.choose(blue, assault.id, 1, false, m -> ready(blue, m, 200)));
        assertFalse(StalemateBreaker.coldWalker(red, rifle, 200, false, false, 3, m -> false, false));
        assertFalse(ready(red, add(red, Role.SNIPER, true), 200));
    }

    @Test void captainLongGunsAndReloadingHealthyAlliesKeepTheirOwnRoles() {
        blue.captain = UUID.randomUUID();
        assertFalse(ready(blue, healthy, 200));
        blue.captain = null;
        healthy.reloadStarted = 190;
        assertFalse(ready(blue, wounded, 200));
        assertFalse(ready(blue, healthy, 200));
        healthy.reloadStarted = -1;
        var longGun = add(blue, Role.RIFLEMAN, false);
        assertFalse(ready(blue, healthy, 200));
        assertTrue(StalemateBreaker.available(longGun, true, false, 4));
    }

    @Test void realContactLocalSightOrReportReturnsControlToDefence() {
        assertFalse(StalemateBreaker.coldWalker(red, rifle, 200, false, false, 6, lastStand::contains, true));
        rifle.sight = blue.anchor;
        rifle.sightAt = 190;
        assertFalse(ready(red, rifle, 200));
        assertTrue(ready(red, rifle, 201));
        red.seenAt = 201;
        red.lastSeen = blue.anchor;
        assertFalse(ready(red, rifle, 201));
    }

    @Test void noWalkThroughGunOrDangerGates() {
        assertFalse(StalemateBreaker.coldWalker(red, rifle, 200, false, true, 6, lastStand::contains, false));
        assertFalse(StalemateBreaker.coldWalker(red, rifle, 200, false, false, 0, lastStand::contains, false));
        rifle.needsDraw = true;
        assertFalse(ready(red, rifle, 200));
        rifle.needsDraw = false;
        rifle.nextShot = 201;
        assertFalse(ready(red, rifle, 200));
        rifle.hurtUntil = 210;
        assertFalse(ready(red, rifle, 201));
        assertTrue(ready(red, rifle, 210));
        red.withdrawn = true;
        assertFalse(ready(red, rifle, 210));
    }
}
