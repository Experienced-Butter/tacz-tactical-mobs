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
        stamped = TacticalEvents.class.getDeclaredMethod("allowStampedBullet", boolean.class, UUID.class, UUID.class,
                boolean.class, boolean.class, UUID.class, UUID.class);
        direct = TacticalEvents.class.getDeclaredMethod("allowDirectDamage", boolean.class, boolean.class,
                boolean.class, UUID.class, boolean.class, boolean.class, UUID.class);
        stamped.setAccessible(true);
        direct.setAccessible(true);
    }

    private static boolean bullet(boolean arena, UUID squad, UUID faction, boolean marked, boolean inArena,
                                  UUID rival, UUID targetFaction) throws Exception {
        return (boolean) stamped.invoke(null, arena, squad, faction, marked, inArena, rival, targetFaction);
    }

    private static boolean hit(boolean marked, boolean arena, boolean hostile, UUID rival,
                               boolean fromSquad, boolean fromArena, UUID source) throws Exception {
        return (boolean) direct.invoke(null, marked, arena, hostile, rival, fromSquad, fromArena, source);
    }

    @Test void arenaVolleyFollowsTheLockedSquadNotJustAColorOrAUuidReference() throws Exception {
        assertTrue(bullet(true, new UUID(1, 2), NAVY, true, true, BLUE, SCARLET));
        assertFalse(bullet(true, THIRD, NAVY, true, true, BLUE, SCARLET));
        assertFalse(bullet(true, RED, SCARLET, true, true, BLUE, SCARLET));
        assertFalse(bullet(true, null, NAVY, true, true, BLUE, SCARLET));
        assertFalse(bullet(true, BLUE, NAVY, true, true, null, SCARLET));
    }

    @Test void conflictingFactionStampMustNotAuthorizeFriendlyFireInAnArena() throws Exception {
        assertFalse(bullet(true, BLUE, SCARLET, true, true, BLUE, new UUID(2, 1)));
    }

    @Test void arenaBulletsCannotReachBystandersOrOtherEncountersAndViceVersa() throws Exception {
        assertFalse(bullet(true, RED, SCARLET, false, false, null, null));
        assertFalse(bullet(true, RED, SCARLET, true, false, RED, NAVY));
        assertFalse(bullet(false, RED, SCARLET, true, true, RED, NAVY));
        assertTrue(bullet(false, RED, SCARLET, false, false, null, null));
    }

    @Test void regularProjectilesUseFactionEvenWhenThereIsNoCurrentRival() throws Exception {
        assertTrue(bullet(false, RED, SCARLET, true, false, null, NAVY));
        assertFalse(bullet(false, THIRD, SCARLET, true, false, null, SCARLET));
        assertFalse(bullet(false, RED, SCARLET, true, false, THIRD, new UUID(2, 1)));
    }

    @Test void unmarkedSourcesIncludingNullAttackerOnlyLoseAccessToArenaVictims() throws Exception {
        // Players and filtered TNT/fire/fall/ownerless sources share this input to the verdict.
        assertFalse(hit(true, true, false, BLUE, false, false, null));
        assertTrue(hit(true, false, false, BLUE, false, false, null));
        assertTrue(hit(false, false, false, null, false, false, null));
    }

    @Test void directArenaDamageRequiresAHostileLockedArenaSquad() throws Exception {
        assertTrue(hit(true, true, true, BLUE, true, true, new UUID(1, 2)));
        assertFalse(hit(true, true, true, BLUE, true, true, THIRD));
        assertFalse(hit(true, true, false, BLUE, true, true, BLUE));
        assertFalse(hit(true, true, false, BLUE, true, false, RED));
        assertFalse(hit(true, true, true, BLUE, true, true, null));
        assertFalse(hit(true, true, true, null, true, true, BLUE));
    }

    @Test void directArenaDamageCannotLeakButRegularHostilityStillMatters() throws Exception {
        assertFalse(hit(true, false, false, null, true, true, RED));
        assertFalse(hit(false, false, false, null, true, true, BLUE));
        assertFalse(hit(true, false, false, null, true, false, RED));
        assertTrue(hit(true, false, true, null, true, false, RED));
        assertTrue(hit(false, false, false, null, true, false, RED));
    }
}
