package com.example.tacztactical.review;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WeaponKnowledge;
import com.example.tacztactical.core.WeaponObservation;
import com.example.tacztactical.runtime.catalog.GunCatalog;
import com.example.tacztactical.runtime.catalog.GunClass;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.WeaponCategory.*;
import static org.junit.jupiter.api.Assertions.*;

class PlanningAndIntelligenceTest {
    private static final UUID PLAYER = new UUID(1, 2);

    @Test void extremeQuotasCannotPromoteUnsupportedRolesOrMutateTheTemplate() {
        assertTrue(SquadPlanner.plan(Integer.MIN_VALUE, Integer.MAX_VALUE, null, Role.CAPTAIN).isEmpty());
        for (Role preference : new Role[]{null, Role.BOUNTY_HUNTER, Role.SHOTGUNNER, Role.ASSAULTER}) {
            var plan = SquadPlanner.plan(Integer.MAX_VALUE, Integer.MAX_VALUE, null, preference);
            assertEquals(7, plan.size());
            assertEquals(Set.of(Role.RIFLEMAN, Role.ASSAULTER), Set.copyOf(plan));
            assertThrows(UnsupportedOperationException.class, () -> plan.set(0, Role.CAPTAIN));
            assertEquals(5, SquadPlanner.plan(Integer.MAX_VALUE, Integer.MIN_VALUE,
                    SquadPlanner.Terrain.UNKNOWN, preference).size());
        }
    }

    @Test void specialistTerrainChecksAreIndependentOfTheApproachRoute() {
        for (int mask = 0; mask < 8; mask++) {
            var terrain = new SquadPlanner.Terrain((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
            for (Role preference : List.of(Role.SNIPER, Role.MACHINE_GUNNER, Role.CAPTAIN)) {
                var roles = SquadPlanner.plan(3, Integer.MAX_VALUE, terrain, preference);
                boolean allowed = preference == Role.CAPTAIN || (preference == Role.SNIPER
                        ? terrain.longSightline() : terrain.firingLane());
                assertEquals(terrain.coveredApproach(), roles.contains(Role.SHOTGUNNER), roles.toString());
                assertEquals(allowed, roles.contains(preference), roles.toString());
                assertEquals(allowed ? 1 : 0, roles.stream().filter(Role::isSpecial).count());
                assertTrue(roles.contains(Role.RIFLEMAN));
                if (preference == Role.CAPTAIN) assertEquals(Role.CAPTAIN, roles.get(roles.size() / 2));
            }
        }
    }

    @Test void allCatalogValuesMapToCoreAndEveryLoadoutMatchesItsAccuracyClass() {
        // Perception converts by enum name; FireControl uses the role's default class.
        for (GunClass type : GunClass.values()) assertNotNull(WeaponCategory.valueOf(type.name()));
        for (Role role : Role.values()) {
            var guns = GunCatalog.defaultsForRole(role.name());
            assertFalse(guns.isEmpty());
            for (String id : guns) {
                var category = WeaponCategory.valueOf(GunCatalog.classify(id).name());
                assertEquals(role.defaultWeapon(), category, role + ": " + id);
                assertEquals(role.needsWarningShot(), category == SNIPER, id);
            }
        }
    }

    @Test void strongestSameTickReportWinsInBothDeliveryOrders() {
        var batch = List.of(new WeaponObservation(PLAYER, MID, 90, .25),
                new WeaponObservation(PLAYER, MACHINE_GUN, 90, .6),
                new WeaponObservation(PLAYER, MID, 90, .85));
        for (var order : List.of(batch, batch.reversed())) {
            var memory = new WeaponKnowledge(PLAYER, 1);
            order.forEach(memory::observe);
            assertEquals(MID, memory.primary(90));
            var known = memory.known(90);
            assertEquals(Set.of(MID, MACHINE_GUN), known);
            assertThrows(UnsupportedOperationException.class, known::clear);
            assertTrue(memory.known(91).isEmpty());
        }
    }

    @Test void uncertainSwitchDoesNotLeakAcrossObserversOrPlayers() {
        var observer = new WeaponKnowledge(PLAYER, 4);
        var captain = new WeaponKnowledge(PLAYER, 4);
        var original = new WeaponObservation(PLAYER, SNIPER, 50, WeaponKnowledge.MIN_CONFIDENCE);
        observer.observe(original);
        captain.observe(original);
        observer.observe(new WeaponObservation(PLAYER, CLOSE, 51, Math.nextDown(WeaponKnowledge.MIN_CONFIDENCE)));
        assertEquals(UNKNOWN, observer.primary(51));
        assertEquals(Set.of(SNIPER, UNKNOWN), observer.known(51));
        assertEquals(SNIPER, captain.primary(51));
        assertThrows(IllegalArgumentException.class,
                () -> captain.observe(new WeaponObservation(new UUID(1, 3), CLOSE, 52, 1)));
        assertEquals(Set.of(SNIPER), captain.known(53));
        assertTrue(captain.known(54).isEmpty());
        assertEquals(Set.of(UNKNOWN), observer.known(54));
        assertTrue(observer.known(55).isEmpty());
    }

    @Test void reportAgeIsBasedOnObservationWithoutEndTickOverflow() {
        var report = new WeaponObservation(PLAYER, null, Long.MAX_VALUE - 1, 1);
        assertEquals(UNKNOWN, report.weapon());
        assertFalse(report.validAt(Long.MAX_VALUE - 2, 2));
        assertTrue(report.validAt(Long.MAX_VALUE, 2));
        assertFalse(report.validAt(Long.MAX_VALUE, 1));
        assertThrows(IllegalArgumentException.class, () -> new WeaponKnowledge(PLAYER, 0));
        assertThrows(IllegalArgumentException.class, () -> new WeaponObservation(PLAYER, MID, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new WeaponObservation(PLAYER, MID, 0, Math.nextUp(1.0)));
    }

    @Test void mixedReportsFallBackThroughSniperMachineGunUnknownThenMid() {
        var observed = EnumSet.allOf(WeaponCategory.class);
        assertEquals(TacticAdvisor.AGAINST_SNIPER, TacticAdvisor.advise(observed));
        observed.remove(SNIPER);
        assertEquals(TacticAdvisor.AGAINST_MG, TacticAdvisor.advise(observed));
        observed.remove(MACHINE_GUN);
        assertEquals(TacticAdvisor.CAUTIOUS_MID, TacticAdvisor.advise(observed));
        observed.remove(UNKNOWN);
        assertEquals(TacticAdvisor.MID, TacticAdvisor.advise(observed));
        observed.remove(MID);
        assertEquals(TacticAdvisor.AGAINST_CLOSE, TacticAdvisor.advise(observed));
    }
}
