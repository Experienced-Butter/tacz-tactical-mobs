package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ArenaPressureFallbackTest {
    private static Encounter team(TacticalDoctrine doctrine) {
        var e = new Encounter(new UUID(9, 1), new Vec3(0, 64, 0), 7, new UUID(9, 2), doctrine, true);
        e.environment = BattleEnvironment.of(EnvironmentKind.OPEN);
        e.engage(new UUID(10, 1), 100);
        return e;
    }

    @Test void onlyUnlinkedAssaultersAfterTwelveQuietSecondsEarnTheNarrowFallback() {
        var e = team(TacticalDoctrine.ASSAULT);
        var advice = TacticAdvisor.MID;
        e.lastHitAt = 100;
        for (long now : new long[]{100, 200, 339}) {
            assertFalse(CoverCoordinator.pushes(e, Role.ASSAULTER, advice, false, now));
        }
        assertTrue(CoverCoordinator.pushes(e, Role.ASSAULTER, advice, false, 340));
        assertTrue(CoverCoordinator.pushes(e, Role.ASSAULTER, advice, true, 100),
                "a linked assault commander already had ordinary push authority before any quiet timeout");
        for (Role other : java.util.EnumSet.of(Role.CAPTAIN, Role.RIFLEMAN, Role.SHOTGUNNER,
                Role.MACHINE_GUNNER, Role.SNIPER, Role.BOUNTY_HUNTER)) {
            assertFalse(CoverCoordinator.pushes(e, other, advice, false, 1000));
        }
        // Legacy callers and policy outside OPEN arena keep their previous gate.
        assertFalse(CoverCoordinator.pushes(e, Role.ASSAULTER, advice, false));
    }

    @Test void confirmedHitWithdrawsFallbackAndOtherDoctrinesDoNotInheritAssaultAggression() {
        var e = team(TacticalDoctrine.ASSAULT);
        e.trackProgress(100); // Starts the team's fight clock, not a hit.
        assertEquals(100, e.engagedSince);
        assertEquals(-1, e.lastHitAt);
        assertTrue(CoverCoordinator.pushes(e, Role.ASSAULTER, TacticAdvisor.MID, false, 340));
        e.confirmedHits = 1;
        e.trackProgress(330);
        assertEquals(330, e.lastHitAt);
        assertFalse(CoverCoordinator.pushes(e, Role.ASSAULTER, TacticAdvisor.MID, false, 500));
        assertFalse(CoverCoordinator.pushes(e, Role.ASSAULTER, TacticAdvisor.MID, false, 569));
        assertTrue(CoverCoordinator.pushes(e, Role.ASSAULTER, TacticAdvisor.MID, false, 570));
        assertFalse(CoverCoordinator.pushes(e, Role.ASSAULTER, TacticAdvisor.AGAINST_CLOSE, false, 570),
                "a positively identified close threat already requires distance");

        var support = team(TacticalDoctrine.FIRE_SUPPORT);
        assertFalse(CoverCoordinator.pushes(support, Role.ASSAULTER, TacticAdvisor.MID, false, 1000));
        var natural = new Encounter(new UUID(9, 3), Vec3.ZERO, 7, new UUID(9, 4), TacticalDoctrine.ASSAULT, false);
        natural.environment = BattleEnvironment.of(EnvironmentKind.OPEN);
        natural.engage(new UUID(10, 2), 100);
        natural.lastHitAt = 100;
        assertFalse(CoverCoordinator.pushes(natural, Role.ASSAULTER, TacticAdvisor.MID, false, 1000));
    }
}
