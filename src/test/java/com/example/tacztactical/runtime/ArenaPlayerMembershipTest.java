package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static com.example.tacztactical.runtime.ArenaPlayers.Side.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaPlayerMembershipTest {
    private final UUID match = UUID.randomUUID(), human = UUID.randomUUID(), other = UUID.randomUUID();
    private final Encounter red = squad(true), blue = squad(true);
    private final ArenaPlayers players = new ArenaPlayers(match, red, blue);

    ArenaPlayerMembershipTest() {
        red.rival = blue.id;
        blue.rival = red.id;
    }

    private static Encounter squad(boolean arena) {
        return new Encounter(UUID.randomUUID(), Vec3.ZERO, 1, UUID.randomUUID(), TacticalDoctrine.defaultDoctrine(), arena);
    }

    @Test void commandWordsAndStaleTicketFailClosed() {
        assertEquals(RED, parse("red"));
        assertEquals(BLUE, parse("Blue"));
        assertNull(parse("green"));
        assertFalse(players.join(match, human, null));
        assertFalse(players.join(UUID.randomUUID(), human, RED));
        assertNull(players.owner(human));
        assertEquals("", players.summary());
    }

    @Test void duplicateJoinIsIdempotentAndSwitchRequiresLeave() {
        assertTrue(players.join(match, human, RED));
        assertTrue(players.join(match, human, RED));
        assertFalse(players.join(match, human, BLUE));
        assertSame(red, players.owner(human));
        assertEquals(1, red.humans.size());
        assertTrue(players.leave(human));
        assertFalse(players.leave(human));
        assertTrue(players.join(match, human, BLUE));
        assertSame(blue, players.owner(human));
        assertFalse(red.combatant(human));
    }

    @Test void onlyRivalPlayersAreOpponentsAndMembershipIsNotSight() {
        players.join(match, human, RED);
        players.join(match, other, BLUE);
        assertFalse(CombatTarget.isOpponent(red, red, human));
        assertFalse(CombatTarget.isOpponent(red, blue, human));
        assertFalse(CombatTarget.isOpponent(red, null, human));
        assertTrue(CombatTarget.isOpponent(red, blue, other));
        assertTrue(CombatTarget.isOpponent(blue, red, human));
        assertNull(red.target);
        assertFalse(CombatTarget.canRefreshRoster(red));
        blue.oppose(red, human, 25);
        assertEquals(human, blue.target);
        assertNull(blue.lastSeen);
        assertFalse(blue.playerMode());
        assertTrue(blue.participants.isEmpty());
        players.leave(human);
        assertFalse(CombatTarget.isOpponent(blue, red, human));
    }

    @Test void damageDoesNotOverwriteAnExistingLivePlayerLock() {
        players.join(match, human, RED);
        red.add(other, Role.CAPTAIN);
        blue.oppose(red, human, 45);
        blue.oppose(red, other, 46);
        assertEquals(human, blue.target);
        players.leave(human);
        blue.oppose(red, other, 47);
        assertEquals(other, blue.target);
    }

    @Test void playersBoostForceWithoutChangingAiRolesOrCommandSlots() {
        red.add(other, Role.CAPTAIN);
        var before = SquadTactics.review(red, 10, true, m -> 1);
        assertTrue(players.join(match, human, RED));
        assertFalse(players.join(match, other, RED));
        var after = SquadTactics.review(red, 10, true, m -> 1);
        assertEquals(before.snapshot(), after.snapshot());
        assertEquals(before.own().alive() + 1, after.own().alive());
        assertEquals(before.own().power() + 1, after.own().power(), 1e-9);
        assertEquals(other, red.captain);
        assertFalse(red.members.containsKey(human));
        assertEquals(1, red.initialSize);
        assertEquals(1, red.members.size());
        assertEquals(0, red.shots());
        assertNull(red.squadCommand);
        assertTrue(red.participants.isEmpty());
    }

    @Test void lastHumanSurvivesButNeverInheritsCommandOrBlocksWithdrawal() {
        assertTrue(ArenaDirector.out(red));
        players.join(match, human, RED);
        assertFalse(ArenaDirector.out(red));
        assertNull(red.captain);
        assertTrue(red.members.isEmpty());
        red.withdrawn = true;
        assertTrue(ArenaDirector.out(red));
        red.withdrawn = false;
        players.retain(id -> false);
        assertTrue(ArenaDirector.out(red));
        assertNull(players.owner(human));
    }

    @Test void disconnectedOrDeadPlayerCannotReturnByUuidAndStopClearsBothTeams() {
        players.join(match, human, RED);
        players.join(match, other, BLUE);
        players.retain(other::equals);
        players.retain(id -> true);
        assertNull(players.owner(human));
        assertSame(blue, players.owner(other));
        players.join(match, human, RED);
        assertTrue(players.summary().contains("redPlayers=1 bluePlayers=1"));
        assertFalse(players.summary().contains(human.toString()));
        players.close();
        players.close();
        assertFalse(players.join(match, other, BLUE));
        assertTrue(red.humans.isEmpty());
        assertTrue(blue.humans.isEmpty());
    }

    @Test void ordinaryAndUnpairedEncountersCannotAdoptPlayers() {
        var ordinary = squad(false);
        assertTrue(ordinary.playerMode());
        assertFalse(new ArenaPlayers(match, ordinary, blue).join(match, human, RED));
        red.rival = null;
        assertFalse(players.join(match, human, BLUE));
        assertFalse(CombatTarget.isOpponent(ordinary, blue, other));
        assertTrue(ordinary.humans.isEmpty());
    }

    @Test void stampedAndDirectFireUseIdenticalTeamProtection() {
        players.join(match, human, RED);
        players.join(match, other, BLUE);
        var ally = players.owner(human);
        var enemy = players.owner(other);
        assertFalse(TacticalEvents.allowDirectDamage(true, true, red.id, red.faction, true, ally.id, ally.faction));
        assertFalse(TacticalEvents.allowStampedBullet(true, true, ally.id, ally.faction, true, red.id, red.faction));
        assertTrue(TacticalEvents.allowStampedBullet(true, true, enemy.id, enemy.faction, true, ally.id, ally.faction));
        assertTrue(TacticalEvents.allowDirectDamage(true, true, ally.id, ally.faction, true, blue.id, blue.faction));
        assertFalse(TacticalEvents.allowDirectDamage(false, true, ally.id, ally.faction, true, blue.id, blue.faction));
    }

    @Test void crossingHumanBodyBlocksTheLaneIncludingAtItsEndpoint() {
        var body = new AABB(2, 0, -.3, 2.6, 1.8, .3);
        var start = new Vec3(0, 1, 0);
        assertTrue(FireControl.crossesAlly(start, new Vec3(8, 1, 0), body));
        assertTrue(FireControl.crossesAlly(start, new Vec3(2, 1, 0), body));
        assertFalse(FireControl.crossesAlly(start, new Vec3(8, 1, 8), body));
    }

    @Test void realAdaptersAreWiredToMembershipAndBothCleanupPaths() throws IOException {
        var base = Path.of("src/main/java/com/example/tacztactical/runtime");
        var targeting = Files.readString(base.resolve("CombatTarget.java"));
        var candidates = targeting.substring(targeting.indexOf("candidates("), targeting.indexOf("static boolean valid("));
        assertTrue(candidates.contains("isOpponent(e, enemy, id)"));
        assertTrue(candidates.contains("ArenaPlayers.loaded(level, id)"));
        assertTrue(candidates.contains("result.add(player)"));
        var fire = Files.readString(base.resolve("FireControl.java"));
        assertTrue(fire.contains("for (var id : e.humans)"));
        var commands = Files.readString(base.resolve("SquadCommands.java"));
        assertTrue(commands.contains("requires(s -> s.hasPermission(2))"));
        assertTrue(commands.contains("literal(\"join\")"));
        assertTrue(commands.contains("literal(\"leave\")"));
        var director = Files.readString(base.resolve("ArenaDirector.java"));
        assertTrue(director.contains("old.players.close()"));
        assertTrue(director.contains("match.players.close()"));
        var events = Files.readString(base.resolve("TacticalEvents.java"));
        assertTrue(events.contains("combatOwner(level, event.getEntity())"));
        assertTrue(events.contains("combatOwner(level, raw)"));
        assertTrue(events.contains("victim.playerDeaths++"));
        assertTrue(events.contains("manager.arena.leave(player.getUUID())"));
    }
}
