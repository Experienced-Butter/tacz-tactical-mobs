package com.example.tacztactical.core.team;

import com.example.tacztactical.core.AdvancePolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.strategy.WeaponHandling;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.*;
import static com.example.tacztactical.core.team.TeamPhasePlanner.Status.*;
import static com.example.tacztactical.core.team.TeamPhasePlanner.plan;
import static org.junit.jupiter.api.Assertions.*;

class TeamPhasePlannerTest {
    private static final EngagementBand BAND = new EngagementBand(19, 30);
    private static final Window ACTIVE = new Window(true, 160, 10, 10, true);
    private static final Window STALLED = new Window(true, 160, 160, 160, false);
    private static final Opposition WEAK = new Opposition(1, 1);
    private static final Member CAP = unit("captain", Role.CAPTAIN, 24, Map.of());
    private static final Member BASE = unit("base", Role.MACHINE_GUNNER, 25, Map.of());
    private static final Destination HARD = dest(1, 24, 18, true);

    private static Gun gun(int rounds) { return new Gun(BAND, rounds, 30, true, false, false, true); }
    private static Destination dest(int x, double remaining, int eta, boolean hard) {
        return new Destination(new Foot(x, 0, 0), remaining, eta, hard);
    }
    private static Member unit(String id, Role role, double distance, Map<Route, Destination> routes) {
        return new Member(id, role, 1, gun(30), new Contact("east", distance, true, true, false, false, 0),
                true, 0, routes);
    }
    private static Member equipment(Member m, Gun gun, boolean hard) {
        return new Member(m.id(), m.role(), m.health(), gun, m.contact(), hard, m.lastMoveTick(), m.routes());
    }
    private static Member forward(double distance, Destination d) {
        return unit("rifle", Role.RIFLEMAN, distance, Map.of(Route.FORWARD, d));
    }
    private static TeamSnapshot snapshot(Window window, Feint feint, Opposition opposition, Member... members) {
        return new TeamSnapshot(300, true, Posture.FREE, false, List.of(members), window,
                Optional.ofNullable(opposition), feint);
    }
    private static TeamSnapshot line(Member... members) { return snapshot(ACTIVE, Feint.DISABLED, null, members); }

    /** Check cross-cutting invariants for every successful scenario, not just the phase label. */
    private static TeamPhasePlan checked(TeamSnapshot s) {
        var result = plan(s);
        assertEquals(PLANNED, result.status());
        var p = result.plan().orElseThrow();
        assertEquals(s.members().size(), p.assignments().size());
        assertTrue(p.minimumFire() >= 1);
        assertTrue(p.assignments().values().stream().filter(Assignment::activeFire).count() >= p.minimumFire());
        var unique = new HashSet<Foot>();
        int movers = 0;
        for (Member m : s.members()) {
            var a = p.assignments().get(m.id());
            assertNotNull(a);
            assertTrue(a.minimumRounds() <= m.gun().rounds());
            a.destination().ifPresent(d -> assertTrue(unique.add(d.feet())));
            if (a.duty() == RELOAD) assertTrue(m.hardCover() && !m.gun().reloading() && !a.activeFire());
            if (a.activeFire()) {
                assertTrue(m.gun().live());
                assertEquals(STATIONARY, a.profile());
                assertTrue(a.duty() == SUPPRESS ? m.contact().suppressionLane() : m.contact().aimedLane());
            }
            if (a.profile() != STATIONARY && a.duty() != EVACUATE) movers++;
        }
        assertTrue(movers <= AdvancePolicy.moverQuota(s.members().size()));
        return p;
    }

    @Test void handlingAndCapacityAffectBandWithoutMakingTheCeilingTheIdeal() {
        var light = WeaponHandling.of(2, .1);
        var rifle = EngagementBand.estimate(Role.RIFLEMAN, WeaponCategory.MID, light, 30, 52);
        var heavy = EngagementBand.estimate(Role.RIFLEMAN, WeaponCategory.MID, WeaponHandling.of(8, .8), 30, 52);
        var large = EngagementBand.estimate(Role.RIFLEMAN, WeaponCategory.MID, light, 80, 52);
        assertTrue(heavy.ideal() < rifle.ideal() && heavy.outer() < rifle.outer());
        assertTrue(rifle.ideal() < rifle.outer() && rifle.outer() < 42 && rifle.outer() < large.outer());
        assertEquals(rifle, EngagementBand.estimate(Role.RIFLEMAN, WeaponCategory.UNKNOWN, light, 30, 42));
        assertEquals(18, EngagementBand.estimate(Role.RIFLEMAN, WeaponCategory.MID, light, 30, 18).outer());
        assertThrows(IllegalArgumentException.class, () -> new EngagementBand(Double.NaN, 12));
        assertThrows(IllegalArgumentException.class, () -> EngagementBand.estimate(Role.CAPTAIN,
                WeaponCategory.MID, light, 30, Double.POSITIVE_INFINITY));
    }

    @Test void commandAndRetreatAreHardGates() {
        assertEquals(NO_COMMANDER, plan(line(BASE, forward(34, HARD))).status());
        assertEquals(NO_TEAM, plan(line(CAP)).status());
        var roster = List.of(CAP, forward(31, HARD));
        for (var posture : Posture.values()) {
            var s = new TeamSnapshot(300, posture != Posture.FREE, posture, false, roster, ACTIVE,
                    Optional.empty(), Feint.DISABLED);
            if (posture == Posture.DEFENSIVE) assertEquals(HOLD_FIRE, checked(s).phase());
            else assertEquals(posture == Posture.WITHDRAWING ? WITHDRAWING : NO_COMMANDER, plan(s).status());
        }
    }

    @Test void noActiveFireIsExplicitEvenWithWarningRoundsOrAFullMagazineBehindAWall() {
        var hidden = new Member("blind", Role.RIFLEMAN, 1, gun(30),
                new Contact("east", 20, false, false, false, false, 0), true, 0, Map.of());
        for (Gun inactive : List.of(gun(0), new Gun(BAND, 30, 30, true, true, false, false),
                new Gun(BAND, 20, 30, true, false, true, false), new Gun(BAND, 1, 30, false, false, false, false))) {
            var result = plan(line(equipment(CAP, inactive, true), hidden));
            assertEquals(NO_ACTIVE_FIRE, result.status());
            assertTrue(result.plan().isEmpty());
        }
    }

    @Test void advanceRequiresAnOutsideUnpinnedLineAndUsefulHardCover() {
        for (var blocked : List.of(forward(30, HARD), forward(28, HARD), forward(33, dest(1, 18, 18, true)),
                forward(33, dest(1, 24, 18, false)), forward(33, dest(1, 24, 49, true)),
                unit("no-route", Role.RIFLEMAN, 35, Map.of()),
                unit("close", Role.ASSAULTER, 35, Map.of(Route.FORWARD, HARD)))) {
            assertEquals(HOLD_FIRE, checked(line(CAP, blocked)).phase());
        }
        var s = line(CAP, forward(31, HARD));
        assertEquals(HOLD_FIRE, checked(new TeamSnapshot(300, true, Posture.FREE, true, s.members(), ACTIVE,
                Optional.empty(), Feint.DISABLED)).phase());
        var stressed = new Member("stressed", Role.RIFLEMAN, 1, gun(30),
                new Contact("east", 36, true, true, false, false, 1.5), true, 0, Map.of(Route.FORWARD, HARD));
        assertEquals(HOLD_FIRE, checked(line(CAP, stressed)).phase());
    }

    @Test void movementIsPreassignedAndTheOnlyCoveringGunNeverLeavesOrReloads() {
        var s = line(equipment(CAP, gun(6), true), forward(30.01, HARD));
        var p = checked(s);
        assertEquals(LIMITED_ADVANCE, p.phase());
        assertEquals(SUPPRESS, p.assignments().get("captain").duty());
        assertEquals(ASSAULT_WALK, p.assignments().get("rifle").profile());
        assertFalse(p.assignments().get("rifle").activeFire());
        assertEquals(HARD, p.assignments().get("rifle").destination().orElseThrow());
        assertEquals(SPRINT_BOUND, checked(line(CAP, forward(31, dest(1, 24, 30, true))))
                .assignments().get("rifle").profile());
        assertEquals(HOLD_FIRE, checked(line(equipment(CAP, gun(5), true), forward(32, HARD))).phase());
        var wrongSector = new Member("captain", Role.CAPTAIN, 1, gun(30),
                new Contact("north", 16, true, true, false, false, 0), true, 0, Map.of());
        assertEquals(HOLD_FIRE, checked(line(wrongSector, forward(35, HARD))).phase());
    }

    @Test void threeObservedIntervalsAreRequiredAndARealStallCanBreachWithoutForwardCover() {
        var assault = unit("assault", Role.ASSAULTER, 9, Map.of(Route.BREACH, dest(3, 4, 14, false)));
        for (var w : List.of(new Window(false, 300, 300, 300, false), new Window(true, 159, 300, 300, false),
                new Window(true, 300, 159, 300, false), new Window(true, 300, 300, 159, false),
                new Window(true, 300, 300, 300, true))) {
            assertEquals(HOLD_FIRE, checked(snapshot(w, Feint.AVAILABLE, WEAK, CAP, BASE, assault)).phase());
        }
        var p = checked(snapshot(STALLED, Feint.DISABLED, WEAK, CAP, BASE, assault));
        assertEquals(BREACH, p.phase());
        assertEquals(2, p.minimumFire());
        assertEquals(SPRINT_BOUND, p.assignments().get("assault").profile());
        assertTrue(p.assignments().values().stream().anyMatch(a -> a.duty() == SUPPRESS));
    }

    @Test void noBreachWithoutEvidenceForceAmmoHealthShortRouteAndSuperiorRemainingFire() {
        var assault = unit("assault", Role.ASSAULTER, 9, Map.of(Route.BREACH, dest(3, 4, 14, false)));
        for (var enemy : new Opposition[]{null, new Opposition(3, 1), new Opposition(1, 2)})
            assertEquals(HOLD_FIRE, checked(snapshot(STALLED, Feint.DISABLED, enemy, CAP, BASE, assault)).phase());
        var wounded = new Member("captain", Role.CAPTAIN, .05, CAP.gun(), CAP.contact(), true, 0, Map.of());
        var far = unit("assault", Role.ASSAULTER, 13, assault.routes());
        var slow = unit("assault", Role.ASSAULTER, 10, Map.of(Route.BREACH, dest(3, 4, 25, true)));
        for (var team : List.of(List.of(wounded, BASE, assault), List.of(CAP, BASE, far), List.of(CAP, BASE, slow),
                List.of(equipment(CAP, gun(6), true), equipment(BASE, gun(6), true), assault))) {
            assertEquals(HOLD_FIRE, checked(snapshot(STALLED, Feint.DISABLED, WEAK, team.toArray(Member[]::new))).phase());
        }
    }

    @Test void feintRequiresAnExplicitUnusedLatchAndHardAmbushSupport() {
        var decoy = unit("bait", Role.RIFLEMAN, 20, Map.of(Route.REAR, dest(6, 28, 14, true)));
        for (var state : Feint.values()) {
            var p = checked(snapshot(STALLED, state, null, CAP, decoy));
            assertEquals(state == Feint.AVAILABLE ? FEINT_WITHDRAW : HOLD_FIRE, p.phase());
            if (state == Feint.AVAILABLE) assertEquals(DECOY, p.assignments().get("bait").duty());
        }
        assertEquals(HOLD_FIRE, checked(snapshot(STALLED, Feint.AVAILABLE, null,
                equipment(CAP, gun(30), false), decoy)).phase());
    }

    private static Member close(String id, double hp, int rounds, boolean sight) {
        return new Member(id, Role.ASSAULTER, hp, gun(rounds),
                new Contact("east", 2, sight, false, true, true, 2), true, 0,
                Map.of(Route.FLANK, dest(6, 2, 12, false), Route.REAR, dest(7, 8, 12, true)));
    }

    @Test void commanderDislodgesOnlyConflictedMembersAndEmergencyExitsDoNotConsumeAttackSlots() {
        var p = checked(line(CAP, close("a", 1, 15, false), close("b", 1, 2, true),
                close("c", .3, 24, true), close("d", 1, 0, true), close("e", 1, 15, false)));
        assertEquals(CQB_DISLODGE, p.phase());
        assertEquals(FLANK, p.assignments().get("a").duty());
        assertEquals(CLOSE_FIRE, p.assignments().get("b").duty());
        for (String id : List.of("c", "d", "e")) assertEquals(EVACUATE, p.assignments().get(id).duty());
        assertEquals(AIMED_FIRE, p.assignments().get("captain").duty());
        assertEquals(NO_ACTIVE_FIRE, plan(line(equipment(CAP, gun(0), true), close("x", 1, 3, false))).status());
        assertEquals(HOLD_FIRE, checked(line(CAP, unit("near", Role.RIFLEMAN, 2, Map.of()))).phase());
    }

    @Test void reloadIsExclusiveStaggeredAndAlwaysBehindHardCover() {
        var empty = equipment(BASE, gun(0), true);
        var p = checked(line(CAP, empty, equipment(forward(25, HARD), gun(2), true)));
        assertEquals(RELOAD, p.assignments().get("base").duty());
        assertEquals(1, p.assignments().values().stream().filter(a -> a.duty() == RELOAD).count());
        assertEquals(OVERWATCH, checked(line(CAP, equipment(BASE, gun(0), false))).assignments().get("base").duty());
        var busy = equipment(forward(25, HARD), new Gun(BAND, 4, 30, true, false, true, true), true);
        var continuing = checked(line(CAP, busy, empty));
        assertTrue(continuing.assignments().values().stream().noneMatch(a -> a.duty() == RELOAD));
        assertEquals(AIMED_FIRE, checked(line(equipment(CAP, gun(1), true), empty)).assignments().get("captain").duty());
    }

    @Test void rotationQuotaDistinctEndpointsAndStableResultsForReorderedInput() {
        var team = new ArrayList<>(List.of(CAP, BASE));
        for (int i = 0; i < 10; i++) {
            var route = Map.of(Route.FORWARD, dest(i / 2, 24, 14, true));
            var soldier = unit("g" + i, Role.RIFLEMAN, 35, route);
            team.add(new Member(soldier.id(), soldier.role(), 1, gun(30), soldier.contact(), true, 10 - i, route));
        }
        var original = checked(line(team.toArray(Member[]::new)));
        assertEquals(3, original.assignments().values().stream().filter(a -> a.duty() == MOVE).count());
        assertEquals(MOVE, original.assignments().get("g9").duty());
        Collections.reverse(team);
        assertEquals(original, checked(line(team.toArray(Member[]::new))));
        assertThrows(UnsupportedOperationException.class, () -> original.assignments().clear());
    }

    @Test void snapshotDefendsAgainstAliasingDuplicateIdsAndPoisonedValues() {
        var routes = new HashMap<>(Map.of(Route.FORWARD, HARD));
        var roster = new ArrayList<>(List.of(CAP, unit("a", Role.RIFLEMAN, 34, routes)));
        var s = new TeamSnapshot(300, true, Posture.FREE, false, roster, ACTIVE, Optional.empty(), Feint.DISABLED);
        routes.clear();
        roster.clear();
        assertEquals(LIMITED_ADVANCE, checked(s).phase());
        assertThrows(IllegalArgumentException.class, () -> line(CAP, CAP));
        assertThrows(IllegalArgumentException.class, () -> forward(Double.NaN, HARD));
        assertThrows(IllegalArgumentException.class, () -> gun(32));
        assertEquals(31, gun(31).rounds());
    }
}
