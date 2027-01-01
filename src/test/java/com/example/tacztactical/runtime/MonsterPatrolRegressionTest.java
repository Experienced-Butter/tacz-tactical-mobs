package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MonsterPatrolRegressionTest {
    @Test void patrolWithoutOpponentIntelligenceStillHasARealAimPolicy() {
        var m = new Encounter.Member(UUID.randomUUID(), Role.RIFLEMAN, 0);
        assertNull(m.local);
        assertSame(TacticAdvisor.CAUTIOUS_MID, MonsterDefense.aimAdvice(m, 122755));
        assertNull(m.local, "self defence must not fabricate contact intelligence");
        assertEquals(0, m.shots);
    }

    @Test void unsampledPatrolYieldsBeforeWorldAccessOrAnyFireReceipt() {
        var m = new Encounter.Member(UUID.randomUUID(), Role.ASSAULTER, 0);
        assertNull(m.local);
        assertNull(m.weapon);
        var defense = new MonsterDefense();
        // No world, encounter or gun operator: attempting to log a shot or use TaCZ would fail.
        assertFalse(defense.tick(null, null, m, null, 122755));
        assertFalse(defense.tick(null, null, m, null, 122760));
        assertFalse(m.aiming);
        assertEquals(0, m.nextShot);
        assertEquals(0, m.shots);
    }
}
