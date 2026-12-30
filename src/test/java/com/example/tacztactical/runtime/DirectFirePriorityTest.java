package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DirectFirePriorityTest {
    @Test void anyVisibleEnemyInsideTheRoleEnvelopeStopsChoreography() {
        var open = BattleEnvironment.of(EnvironmentKind.OPEN);
        assertTrue(GunnerBrain.shouldStopForShot(Role.SHOTGUNNER, open, true, 12, 1));
        assertFalse(GunnerBrain.shouldStopForShot(Role.SHOTGUNNER, open, true, 12.01, 1));
        assertTrue(GunnerBrain.shouldStopForShot(Role.ASSAULTER, open, true, 21, 1));
        assertTrue(GunnerBrain.shouldStopForShot(Role.MACHINE_GUNNER, open, true, 30, .8));
        assertTrue(GunnerBrain.shouldStopForShot(Role.RIFLEMAN, open, true, 40, .8));
        assertFalse(GunnerBrain.shouldStopForShot(Role.RIFLEMAN, open, false, 5, 1));
        assertFalse(GunnerBrain.shouldStopForShot(Role.RIFLEMAN, open, true, 53, 1));
    }

    @Test void criticalHealthAndClosedTerrainKeepTheExistingSurvivalEnvelope() {
        var open = BattleEnvironment.of(EnvironmentKind.OPEN);
        var close = BattleEnvironment.of(EnvironmentKind.CLOSE);
        assertFalse(GunnerBrain.shouldStopForShot(Role.ASSAULTER, open, true, 5, WithdrawalPolicy.CRITICAL_HEALTH));
        assertTrue(GunnerBrain.shouldStopForShot(Role.ASSAULTER, open, true, 5, WithdrawalPolicy.CRITICAL_HEALTH + .01));
        assertFalse(GunnerBrain.shouldStopForShot(Role.RIFLEMAN, close, true, 40, 1));
        assertTrue(GunnerBrain.shouldStopForShot(Role.RIFLEMAN, close, true, 32, 1));
    }
}
