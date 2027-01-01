package com.example.tacztactical.runtime;

import com.example.tacztactical.core.conflict.ForceBalancePolicy.Decision;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TeamWithdrawalSwitchTest {
    @Test void disabledSwitchOnlySuppressesTeamWithdrawalNotNormalCombatDecisions() {
        assertTrue(SquadTactics.allowWithdrawal(Decision.WITHDRAW_TEAM, true));
        assertFalse(SquadTactics.allowWithdrawal(Decision.WITHDRAW_TEAM, false));
        assertTrue(SquadTactics.allowWithdrawal(Decision.HOLD, false));
        assertTrue(SquadTactics.allowWithdrawal(Decision.LAST_STAND, false));
    }
}
