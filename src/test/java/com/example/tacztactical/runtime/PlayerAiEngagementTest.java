package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.example.tacztactical.runtime.ArenaPlayers.Side.*;
import static org.junit.jupiter.api.Assertions.*;

class PlayerAiEngagementTest {
    private final UUID ticket = UUID.randomUUID(), player = UUID.randomUUID(), bot = UUID.randomUUID();
    private final Encounter red = team(), blue = team();
    private final ArenaPlayers players = new ArenaPlayers(ticket, red, blue);
    private final Encounter.Member rifle = blue.add(UUID.randomUUID(), Role.RIFLEMAN);

    private static Encounter team() {
        return new Encounter(UUID.randomUUID(), Vec3.ZERO, 1, UUID.randomUUID(), TacticalDoctrine.defaultDoctrine(), true);
    }

    PlayerAiEngagementTest() {
        red.rival = blue.id;
        blue.rival = red.id;
        red.add(bot, Role.ASSAULTER);
        blue.oppose(red, bot, 10);
        blue.lastSeen = rifle.sight = new Vec3(35, 1, 0);
        blue.seenAt = rifle.sightAt = rifle.aimSince = 11;
    }

    private UUID scan(double distance, boolean lineOfSight) {
        return Perception.closePlayer(blue, red, rifle, id -> id, id -> distance, id -> lineOfSight);
    }

    @Test void playerImpactBreaksFreshBotLockWithoutInventingSightOrFiring() {
        assertTrue(players.join(ticket, player, RED));
        blue.oppose(red, player, 12);
        assertTrue(blue.hit(player, rifle, WeaponCategory.UNKNOWN, 12, 12).counted());
        assertEquals(player, blue.target);
        assertEquals(CombatState.ENGAGED, blue.state);
        assertEquals(player, rifle.incoming);
        assertTrue(rifle.hurtUntil > 12);
        assertNull(blue.lastSeen);
        assertNull(rifle.sight);
        assertEquals(-1, rifle.aimSince);
        assertFalse(blue.playerMode());
        assertEquals(0, blue.shots());
    }

    @Test void closeVisiblePlayerCanSupersedeFreshReportWithoutCaptain() {
        players.join(ticket, player, RED);
        assertNull(blue.captain);
        assertEquals(bot, blue.target);
        UUID seen = scan(12, true);
        assertEquals(player, seen);
        blue.engage(seen, 12);
        assertEquals(player, blue.target);
        assertNull(scan(2, true), "already checked lock is not a new contact");
    }

    @Test void nearWallAndDistantOrUnloadedPlayersAreNotUrgentContacts() {
        players.join(ticket, player, RED);
        assertNull(scan(1, false));
        assertNull(scan(12.01, true));
        assertNull(Perception.closePlayer(blue, red, rifle, id -> null,
                p -> fail("unloaded location"), p -> fail("unloaded ray")));
        assertFalse(Perception.inView(new Vec3(1, 0, 0), new Vec3(-4, 0, 0)));
        assertEquals(bot, blue.target);
        assertEquals(11, rifle.aimSince);
    }

    @Test void ordinaryBotImpactAndRepeatedPlayerImpactsDoNotResetAim() {
        UUID second = UUID.randomUUID();
        red.add(second, Role.SHOTGUNNER);
        blue.oppose(red, second, 12);
        assertEquals(bot, blue.target);
        assertEquals(11, rifle.aimSince);
        players.join(ticket, player, RED);
        blue.oppose(red, player, 13);
        rifle.aimSince = 14;
        blue.oppose(red, player, 15);
        blue.oppose(red, second, 50);
        assertEquals(player, blue.target);
        assertEquals(14, rifle.aimSince);
    }

    @Test void simultaneousHumanAttackersDoNotThrashOrPermanentlyOwnFocus() {
        UUID second = UUID.randomUUID();
        players.join(ticket, player, RED);
        players.join(ticket, second, RED);
        blue.oppose(red, player, 15);
        blue.engage(player, 30);
        blue.oppose(red, second, 34);
        assertEquals(player, blue.target);
        blue.oppose(red, second, 35);
        assertEquals(second, blue.target);
    }

    @Test void deathLeaveDropsLockAndReturnNeedsFreshJoinAndEvidence() {
        players.join(ticket, player, RED);
        blue.oppose(red, player, 12);
        blue.lastSeen = rifle.sight = new Vec3(1, 1, 1);
        red.playerKills = red.playerDeaths = 1;
        assertTrue(players.leave(player));
        assertTrue(CombatTarget.replaceLost(blue, red, bot, 13));
        assertEquals(bot, blue.target);
        assertNull(blue.lastSeen);
        assertNull(rifle.sight);
        assertNull(scan(1, true));
        blue.oppose(red, player, 14);
        assertFalse(CombatTarget.replaceLost(blue, red, player, 14));
        assertEquals(bot, blue.target);
        assertTrue(players.join(ticket, player, RED));
        assertEquals(bot, blue.target);
        assertEquals(player, scan(1, true));
        blue.oppose(red, player, 15);
        assertEquals(player, blue.target);
        assertTrue(players.summary().contains("redPlayerKills=1"));
        assertTrue(players.summary().contains("redPlayerDeaths=1"));
    }

    @Test void allyOutsiderPrunedAndWrongRivalNeverQualify() {
        assertNull(scan(1, true));
        players.join(ticket, player, BLUE);
        assertNull(scan(1, true));
        assertTrue(players.leave(player));
        players.join(ticket, player, RED);
        blue.oppose(red, player, 12);
        players.retain(id -> false);
        assertTrue(CombatTarget.replaceLost(blue, red, bot, 13));
        assertNull(scan(1, true));
        Encounter foreign = team();
        foreign.humans.add(player);
        assertNull(Perception.closePlayer(blue, foreign, rifle, id -> id, id -> 1, id -> true));
        blue.oppose(foreign, player, 14);
        assertEquals(bot, blue.target);
    }

    @Test void lastRemainingHumanNeedsEvidenceAndLostLockDoesNotResetTeamHistory() {
        players.join(ticket, player, RED);
        red.members.clear();
        blue.recordDamage(bot, 5);
        assertFalse(CombatTarget.replaceLost(blue, red, player, 12));
        blue.loseArenaFocus();
        assertNull(blue.target);
        assertNull(rifle.sight);
        assertNull(blue.lastSeen);
        assertEquals(red.id, blue.rival);
        assertEquals(5, blue.inflictedDamage);
        assertNull(scan(1, false));
        blue.oppose(red, player, 13);
        assertEquals(player, blue.target);
        assertEquals(5, blue.inflictedDamage);
    }

    @Test void boundedProbeRotatesPastFourOccludedHumans() {
        for (int i = 0; i < 4; i++) players.join(ticket, UUID.randomUUID(), RED);
        players.join(ticket, player, RED);
        var rays = new AtomicInteger();
        assertNull(Perception.closePlayer(blue, red, rifle, id -> id, id -> 2,
                id -> { rays.incrementAndGet(); return player.equals(id); }));
        assertEquals(4, rays.get());
        assertEquals(player, Perception.closePlayer(blue, red, rifle, id -> id, id -> 2, player::equals));
    }
}
