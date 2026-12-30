package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.StrategicAdvisor;
import com.example.tacztactical.core.strategy.TacticalRoster;
import com.example.tacztactical.core.strategy.WeaponHandling;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import com.example.tacztactical.runtime.catalog.GunCatalog;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static org.junit.jupiter.api.Assertions.*;

/** Runtime boundaries without spawning entities: synthetic adapter samples, real AI and deployment methods. */
class LargeBattleWeightRuntimeTest {
    private static final UUID ID = new UUID(0, 12);
    private static final BattleEnvironment CLOSE = BattleEnvironment.of(EnvironmentKind.CLOSE);
    private static final WeaponHandling M249 = WeaponHandling.of(8, .30);
    private static final WeaponHandling M700 = WeaponHandling.of(6.5, .30);

    private static Encounter team(TacticalDoctrine doctrine) {
        return new Encounter(ID, Vec3.ZERO, 6, ID, doctrine, true);
    }

    private static TaczGunAdapter.State sample(String id, int rounds, double kg, double ads, double draw, double sprint) {
        return new TaczGunAdapter.State(ResourceLocation.parse(id), rounds, 30, false, false, false,
                0, 0, 0, false, false, true, false, true, kg, ads, draw, sprint);
    }

    @Test void missingLoadoutKeepsOriginalOpenTimings() {
        var e = team(TacticalDoctrine.LINE_INFANTRY);
        var m = e.add(ID, RIFLEMAN);
        assertEquals(EnvironmentKind.OPEN, e.environment.kind());
        assertEquals(WeaponHandling.of(0, 0), m.handling());
        assertEquals(0, m.handling().settleBonusTicks());
        assertEquals(10, FireControl.delay(e, m, TacticAdvisor.MID, false));
        assertEquals(14, FireControl.delay(e, m, TacticAdvisor.CAUTIOUS_MID, false));
        assertEquals(7, FireControl.delay(e, m, TacticAdvisor.CAUTIOUS_MID, true));
    }

    @Test void sameRiflemanGetsTheHeldGunsDelayNotTheRoleDefault() {
        var e = team(TacticalDoctrine.LINE_INFANTRY);
        var m = e.add(ID, RIFLEMAN);
        FireControl.refreshHandling(m, sample(GunCatalog.DEFAULT_PISTOL, 10, 1, .16F, .4, .2));
        assertEquals(10, FireControl.delay(e, m, TacticAdvisor.MID, false));
        FireControl.refreshHandling(m, sample(GunCatalog.DEFAULT_RIFLE, 10, 3.5, .20F, .4, .2));
        assertEquals(11, FireControl.delay(e, m, TacticAdvisor.MID, false));
        FireControl.refreshHandling(m, sample(GunCatalog.DEFAULT_MACHINE_GUN, 10, 8, .30F, .4, .2));
        assertEquals(14, FireControl.delay(e, m, TacticAdvisor.MID, false));
        assertFalse(m.handling().deliberateSupport(m.role));
    }

    @Test void adapterRefreshIgnoresAmmoButDetectsAttachmentsAndReplacements() {
        var m = team(TacticalDoctrine.FIRE_SUPPORT).add(ID, MACHINE_GUNNER);
        assertTrue(FireControl.refreshHandling(m, sample("pack:custom", 22, 5.9, .2, .7, .3)));
        assertEquals(new WeaponHandling(5.9, .2, .7, .3), m.handling());
        assertFalse(FireControl.refreshHandling(m, sample("pack:custom", 17, 5.9, .2, .7, .3)));
        assertFalse(m.handling().deliberateSupport(m.role));
        assertTrue(FireControl.refreshHandling(m, sample("pack:custom", 17, 6, .2, .7, .3)));
        assertTrue(m.handling().deliberateSupport(m.role));
        assertTrue(FireControl.refreshHandling(m, sample("pack:custom", 17, 6, .3, .8, .4)));
        assertEquals(new WeaponHandling(6, .3, .8, .4), m.handling());
        assertTrue(FireControl.refreshHandling(m, sample("pack:other", 17, 6, .3, .8, .4)));
        assertEquals("pack:other", m.weapon);
        m.forgetContact();
        assertFalse(FireControl.refreshHandling(m, sample("pack:other", 17, 6, .3, .8, .4)));
    }

    @Test void badPackHintsCannotBreakTheStrictCoreOrGrantReadiness() {
        var m = team(TacticalDoctrine.ASSAULT).add(ID, ASSAULTER);
        var state = sample("pack:invalid", 7, Double.NaN, -1, Double.POSITIVE_INFINITY, -.4);
        assertTrue(FireControl.refreshHandling(m, state));
        assertEquals(WeaponHandling.of(0, 0), m.handling());
        assertEquals(7, state.loadedRounds());
        assertFalse(FireControl.refreshHandling(m, sample("pack:invalid", 7, 0, 0, .7, .4)));
    }

    @Test void suppressiveFireKeepsItsOriginalPriorityAndBurstLimit() {
        var e = team(TacticalDoctrine.OVERWATCH);
        var m = e.add(ID, MACHINE_GUNNER);
        m.updateHandling(GunCatalog.DEFAULT_MACHINE_GUN, M249);
        assertTrue(FireControl.suppressing(e, m, OrderType.HOLD));
        assertEquals(11, FireControl.delay(e, m, TacticAdvisor.CAUTIOUS_MID, true));
        assertEquals(30, FireControl.burstLimit(m.role, true, Integer.MAX_VALUE, e.environment));
    }

    @Test void cautionAndDoctrineRemainAdditiveOutsideSuppression() {
        var e = team(TacticalDoctrine.OVERWATCH);
        var m = e.add(ID, RIFLEMAN);
        m.updateHandling(GunCatalog.DEFAULT_RIFLE, WeaponHandling.of(3.5, .2));
        assertEquals(14, FireControl.delay(e, m, TacticAdvisor.MID, false));
        assertEquals(18, FireControl.delay(e, m, TacticAdvisor.AGAINST_MG, false));
        assertEquals(8, FireControl.delay(e, m, TacticAdvisor.AGAINST_MG, true));
    }

    @Test void m700RetainsTheWarningDelayEvenWhenOrderedToSuppress() {
        var e = team(TacticalDoctrine.OVERWATCH);
        var m = e.add(ID, SNIPER);
        assertEquals(24, FireControl.delay(e, m, TacticAdvisor.MID, true));
        m.updateHandling(GunCatalog.DEFAULT_SNIPER, M700);
        assertEquals(27, FireControl.delay(e, m, TacticAdvisor.MID, true));
        assertEquals(27, FireControl.delay(e, m, TacticAdvisor.AGAINST_SNIPER, false));
        assertFalse(m.handling().deliberateSupport(m.role));
    }

    @Test void ordinarySprintRequestsDependOnBothRoleAndMeasuredWeight() {
        var e = team(TacticalDoctrine.ASSAULT);
        var m = e.add(ID, MACHINE_GUNNER);
        m.updateHandling(GunCatalog.DEFAULT_MACHINE_GUN, M249);
        assertEquals(MovementState.WALK, GunnerBrain.tacticalMovement(m, true));
        m.updateHandling("tacz:rpk", WeaponHandling.of(4.5, .17));
        assertEquals(MovementState.RUN, GunnerBrain.tacticalMovement(m, true));
        assertEquals(MovementState.WALK, GunnerBrain.tacticalMovement(m, false));
        var rifle = e.add(new UUID(1, 1), RIFLEMAN);
        rifle.updateHandling(GunCatalog.DEFAULT_MACHINE_GUN, M249);
        assertEquals(MovementState.RUN, GunnerBrain.tacticalMovement(rifle, true));
    }

    @Test void heavyGunsSettleWhileHiddenWithoutSpendingTheirExposureBudget() {
        for (Role role : List.of(MACHINE_GUNNER, SNIPER)) {
            var e = team(TacticalDoctrine.OVERWATCH);
            var m = e.add(ID, role);
            boolean mg = role == MACHINE_GUNNER;
            m.updateHandling(GunCatalog.defaultForRole(role.name()), mg ? M249 : M700);
            int wait = FireControl.delay(e, m, TacticAdvisor.CAUTIOUS_MID, mg);
            var budget = PeekCycle.Budget.forRole(role, mg);
            var state = PeekCycle.hidden(0, budget);
            for (int t = 0; t < wait; t++) {
                var step = PeekCycle.tick(state, t, peekInput(true, false, false));
                assertEquals(PeekCycle.Action.HOLD, step.action());
                state = step.state();
            }
            var start = PeekCycle.tick(state, wait, peekInput(true, true, false));
            assertEquals(PeekCycle.Action.MOVE_OUT, start.action());
            assertEquals(wait, start.state().startTick());
            assertEquals(new PeekCycle.Budget(mg ? 24 : 6, mg ? 10 : 1), start.state().budget());
            var expose = PeekCycle.tick(start.state(), wait + 1, peekInput(false, true, false));
            var blocked = PeekCycle.tick(expose.state(), wait + 2, peekInput(false, true, false));
            assertEquals(PeekCycle.Action.HOLD, blocked.action());
            assertEquals(PeekCycle.Action.FIRE, PeekCycle.tick(blocked.state(), wait + 3, peekInput(false, true, true)).action());
        }
    }

    private static PeekCycle.Input peekInput(boolean hidden, boolean ready, boolean clear) {
        return new PeekCycle.Input(hidden, !hidden, ready, true, clear, false, false, CoverTactics.Status.SAFE);
    }

    @Test void actualDeploymentTemplatesReserveCaptainAndGunnerAcrossDoctrines() {
        for (var doctrine : TacticalDoctrine.values()) for (var kind : EnvironmentKind.values()) {
            for (int size : List.of(6, 7)) {
                var template = SquadDeployment.roles(doctrine, 4, size, null, new Random(91));
                var roles = TacticalRoster.adaptForLargeBattle(template, BattleEnvironment.of(kind));
                assertEquals(size, roles.size());
                assertEquals(1, Collections.frequency(roles, CAPTAIN));
                assertEquals(1, Collections.frequency(roles, MACHINE_GUNNER));
                if (kind == EnvironmentKind.CLOSE) {
                    assertEquals(size - 3, roles.stream().filter(r -> r.defaultWeapon() == WeaponCategory.CLOSE).count());
                    assertTrue(roles.contains(SHOTGUNNER));
                }
            }
        }
    }

    @Test void actualSizeNotRequestedSizeSelectsTheLegacyFivePersonPolicy() {
        for (var doctrine : TacticalDoctrine.values()) {
            var template = SquadDeployment.roles(doctrine, 3, 7, null, new Random(42));
            assertEquals(5, template.size());
            var roles = TacticalRoster.adaptForLargeBattle(template, CLOSE);
            assertEquals(TacticalRoster.adapt(template, CLOSE), roles);
            assertFalse(roles.contains(MACHINE_GUNNER));
        }
    }

    @Test void pressureAndSearchLeaveTheGunnerAtAStationNotARelay() {
        for (var doctrine : TacticalDoctrine.values()) for (var kind : EnvironmentKind.values()) {
            var env = BattleEnvironment.of(kind);
            for (int size : List.of(6, 7)) {
                var roles = TacticalRoster.adaptForLargeBattle(SquadDeployment.roles(doctrine, 4, size, null, new Random(13)), env);
                var snapshot = new StrategicAdvisor.Snapshot(size, roles, true, 1, 1, 0,
                        OrderType.SUPPRESS, 0, true, 90, 180, false);
                var directive = StrategicAdvisor.advise(env, DoctrineCatalog.profile(doctrine), snapshot);
                assertTrue(directive.advance());
                assertTrue(directive.baseOfFireRoles().contains(MACHINE_GUNNER));
                assertFalse(directive.maneuverRoles().contains(MACHINE_GUNNER));
                assertFalse(CoverCoordinator.maneuver(MACHINE_GUNNER, directive));
                assertEquals(CoverTactics.Purpose.STATION, CoverCoordinator.purpose(MACHINE_GUNNER,
                        directive.order(), 30, true, env, directive));
            }
        }
    }
}
