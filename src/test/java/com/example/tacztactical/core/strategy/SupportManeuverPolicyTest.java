package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SupportManeuverPolicyTest {
    private static final BattleEnvironment BROKEN = BattleEnvironment.of(EnvironmentKind.BROKEN);

    private static StrategicAdvisor.Snapshot snapshot(List<Role> alive) {
        return new StrategicAdvisor.Snapshot(7, alive, true, 1, .8, 0,
                OrderType.HOLD, 4, false, 20, 20, false);
    }

    @Test void survivingSupportsKeepBoundingWhenAllCloseRolesAreGone() {
        var alive = List.of(Role.CAPTAIN, Role.MACHINE_GUNNER, Role.RIFLEMAN);
        var s = snapshot(alive);
        var advise = StrategicAdvisor.advise(BROKEN, DoctrineCatalog.profile(TacticalDoctrine.FIRE_SUPPORT), s);
        assertEquals("severe_losses", advise.reason());
        var support = StrategicAdvisor.ensureSupportManeuver(advise, BROKEN, s);
        assertTrue(support.coordinated());
        assertTrue(support.advance());
        assertEquals(Set.of(Role.RIFLEMAN), support.maneuverRoles());
        assertFalse(support.baseOfFireRoles().contains(Role.RIFLEMAN));
        assertTrue(support.baseOfFireRoles().containsAll(Set.of(Role.CAPTAIN, Role.MACHINE_GUNNER)));
        assertEquals("support_bound", support.reason());
    }

    @Test void noBorrowedManeuverForLoneOrFragileTeams() {
        var lone = snapshot(List.of(Role.CAPTAIN));
        var solo = StrategicAdvisor.advise(BROKEN, DoctrineCatalog.profile(TacticalDoctrine.FIRE_SUPPORT), lone);
        assertSame(solo, StrategicAdvisor.ensureSupportManeuver(solo, BROKEN, lone));
        var fragile = new StrategicAdvisor.Snapshot(7, List.of(Role.CAPTAIN, Role.RIFLEMAN), true,
                .35, .2, 1, OrderType.FLANK, 1, false, 20, 20, true);
        var passive = StrategicAdvisor.advise(BROKEN, DoctrineCatalog.profile(TacticalDoctrine.OVERWATCH), fragile);
        assertSame(passive, StrategicAdvisor.ensureSupportManeuver(passive, BROKEN, fragile));
        var open = BattleEnvironment.of(EnvironmentKind.OPEN);
        var s = snapshot(List.of(Role.CAPTAIN, Role.RIFLEMAN));
        var a = StrategicAdvisor.advise(open, DoctrineCatalog.profile(TacticalDoctrine.OVERWATCH), s);
        assertSame(a, StrategicAdvisor.ensureSupportManeuver(a, open, s));
    }
}
