package com.example.tacztactical.review.pvp;

import com.example.tacztactical.runtime.TacticalEvents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Calls the actual verdicts used by incoming(), not a copy of their boolean expressions. */
class DamageGateTest {
    private static final UUID RED = new UUID(1, 1), BLUE = new UUID(1, 2), THIRD = new UUID(1, 3);
    private static final UUID SCARLET = new UUID(2, 1), NAVY = new UUID(2, 2);
    private static Method stamped, direct;

    @BeforeAll static void bind() throws Exception {
        Class<?>[] signature = {boolean.class, boolean.class, UUID.class, UUID.class, boolean.class, UUID.class, UUID.class};
        stamped = TacticalEvents.class.getDeclaredMethod("allowStampedBullet", signature);
        direct = TacticalEvents.class.getDeclaredMethod("allowDirectDamage", signature);
        stamped.setAccessible(true);
        direct.setAccessible(true);
    }

    private static void both(boolean expected, boolean fighting, boolean arena, UUID squad, UUID faction,
                             boolean victimArena, UUID victim, UUID targetFaction) throws Exception {
        for (Method gate : new Method[]{stamped, direct}) {
            assertEquals(expected, gate.invoke(null, fighting, arena, squad, faction, victimArena, victim, targetFaction), gate.getName());
        }
    }

    @Test void rivalAndThirdTeamCanDamageCombatantsWithoutARivalWhitelist() throws Exception {
        both(true, true, true, new UUID(1, 2), NAVY, true, RED, SCARLET);
        both(true, true, true, THIRD, NAVY, true, RED, SCARLET);
        both(true, true, false, THIRD, NAVY, true, RED, SCARLET);
        both(true, true, true, null, NAVY, true, RED, SCARLET);
    }

    @Test void conflictingOrMissingFactionCannotAuthorizeSameSquadDamage() throws Exception {
        both(false, true, true, RED, SCARLET, true, RED, SCARLET);
        both(false, true, true, new UUID(1, 1), NAVY, true, RED, SCARLET);
        both(false, true, true, RED, null, true, RED, SCARLET);
        both(false, false, false, RED, NAVY, false, RED, SCARLET);
    }

    @Test void alliedFactionRemainsProtectedEvenAcrossArenaBoundary() throws Exception {
        both(false, true, true, BLUE, SCARLET, true, RED, new UUID(2, 1));
        both(false, true, false, THIRD, SCARLET, true, RED, SCARLET);
        both(false, true, true, RED, SCARLET, false, THIRD, SCARLET);
        both(false, true, true, null, SCARLET, true, RED, SCARLET);
    }

    @Test void arenaMayReachOutsideOnlyDuringCombatIncludingRawOwnerExplosions() throws Exception {
        both(true, true, true, RED, SCARLET, false, null, null);
        both(true, true, true, RED, SCARLET, false, THIRD, NAVY);
        both(false, false, true, RED, SCARLET, false, null, null);
        both(false, false, true, RED, SCARLET, false, THIRD, NAVY);
    }

    @Test void regularHostilityStillWorksIndependentOfArenaClock() throws Exception {
        for (boolean fighting : new boolean[]{false, true}) {
            both(true, fighting, false, RED, SCARLET, false, THIRD, NAVY);
            both(false, fighting, false, THIRD, SCARLET, false, RED, new UUID(2, 1));
            both(true, fighting, false, RED, SCARLET, false, null, null);
            both(true, fighting, false, null, null, false, RED, SCARLET);
            both(true, fighting, false, null, null, false, null, null);
        }
    }

    @Test void lavaFallFirePlayersAndUnownedTntAreNotSquadsAndOnlyBlockedDuringCountdown() throws Exception {
        // These DamageSources intentionally share an unmarked raw owner at the permission boundary.
        assertEquals(true, direct.invoke(null, true, false, null, null, true, RED, SCARLET));
        assertEquals(false, direct.invoke(null, false, false, null, null, true, RED, SCARLET));
        assertEquals(true, direct.invoke(null, false, false, null, null, false, RED, SCARLET));
    }

    @Test void countdownAlsoBlocksRivalAndThirdSquad() throws Exception {
        both(false, false, true, BLUE, NAVY, true, RED, SCARLET);
        both(false, false, false, THIRD, NAVY, true, RED, SCARLET);
        both(false, false, true, null, null, false, null, null);
    }
}
