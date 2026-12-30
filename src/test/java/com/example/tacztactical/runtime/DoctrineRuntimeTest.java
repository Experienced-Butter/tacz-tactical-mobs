package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.arena.ArenaRules;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static org.junit.jupiter.api.Assertions.*;

/** Runtime contracts that need neither a level nor a game bootstrap. */
class DoctrineRuntimeTest {
    private static Encounter squad(TacticalDoctrine doctrine, boolean arena) {
        UUID id = UUID.randomUUID();
        Encounter e = new Encounter(id, Vec3.ZERO, 2, id, doctrine, arena);
        e.add(UUID.randomUUID(), Role.RIFLEMAN);
        e.add(UUID.randomUUID(), Role.ASSAULTER);
        return e;
    }

    @Test void legacyRecordsDefaultToSelfFactionAndPlayerTarget() {
        var original = squad(ASSAULT, false);
        original.engage(UUID.randomUUID(), 100);
        var tag = EncounterCodec.write(original);
        for (String key : List.of("faction", "targetKind", "doctrine", "arena", "confirmedHits", "lostShots", "lostReloads")) {
            tag.remove(key);
        }
        var restored = EncounterCodec.read(tag);
        assertNotNull(restored);
        assertEquals(original.id, restored.faction);
        assertTrue(restored.playerMode());
        assertFalse(restored.arena);
        assertEquals(LINE_INFANTRY, restored.doctrine);
        assertTrue(restored.participants.contains(original.target));
        assertEquals(0, restored.shots());
    }

    @Test void rosterLockDoesNotLeakSightOrReactToPlayerLifecycle() {
        Encounter red = squad(ASSAULT, true), blue = squad(OVERWATCH, true);
        var target = blue.members.keySet().iterator().next();
        red.oppose(blue, target, 101);
        red.suspend(102);
        red.enterNether(103, 20);
        assertEquals(CombatState.ENGAGED, red.state);
        assertEquals(blue.id, red.rival);
        assertEquals(target, red.target);
        assertFalse(red.waiting() || red.paused() || red.playerMode());
        assertTrue(red.participants.isEmpty());
        assertNull(red.lastSeen);
        assertNull(red.clue);
        assertEquals(0, red.searchUntil);
        assertTrue(red.members.values().stream().allMatch(m -> m.sight == null && m.local != null));
    }

    @Test void arenaRejectsAlliesOutsidersAndTargetChurn() {
        Encounter red = squad(ASSAULT, true), blue = squad(OVERWATCH, true);
        var ally = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1, red.faction, FIRE_SUPPORT, true);
        assertFalse(red.hostile(ally));
        assertFalse(red.hostile(squad(FIRE_SUPPORT, false)));
        var ids = List.copyOf(blue.members.keySet());
        red.oppose(blue, ids.getFirst(), 1);
        red.lastSeen = Vec3.ZERO;
        red.oppose(blue, ids.getLast(), 2);
        var outsider = squad(LINE_INFANTRY, true);
        red.oppose(outsider, outsider.members.keySet().iterator().next(), 3);
        assertEquals(ids.getFirst(), red.target);
        assertSame(Vec3.ZERO, red.lastSeen);
        blue.members.remove(red.target);
        red.oppose(blue, ids.getLast(), 4);
        assertEquals(ids.getLast(), red.target);
        assertNull(red.lastSeen);
    }

    @Test void squadModePersistsWithoutParticipantsAndPatrolRestoresPlayerMode() {
        var a = squad(FIRE_SUPPORT, false);
        var b = squad(ASSAULT, false);
        a.engage(UUID.randomUUID(), 10);
        a.oppose(b, b.members.keySet().iterator().next(), 11);
        a.lostShots = 9;
        a.lostReloads = 2;
        a.confirmedHits = 3;
        assertTrue(a.participants.isEmpty());
        var copy = EncounterCodec.read(EncounterCodec.write(a));
        assertNotNull(copy);
        assertEquals(FIRE_SUPPORT, copy.doctrine);
        assertEquals(b.id, copy.rival);
        assertFalse(copy.playerMode());
        assertTrue(copy.participants.isEmpty());
        assertEquals(9, copy.shots());
        assertEquals(2, copy.reloads());
        assertEquals(3, copy.confirmedHits);
        copy.patrol();
        assertTrue(copy.playerMode());
        assertNull(copy.rival);
        assertNull(copy.target);
    }

    @Test void orphanedAndSelfRivalRecordsAreRejected() {
        var team = squad(OVERWATCH, false);
        var tag = EncounterCodec.write(team);
        tag.putString("targetKind", "SQUAD");
        assertNull(EncounterCodec.read(tag));
        tag.putUUID("rival", team.id);
        assertNull(EncounterCodec.read(tag));
    }

    @Test void arenaIsExcludedFromCapacityAndOverworldSave() {
        var manager = new SquadManager();
        assertFalse(manager.arena.active() || manager.arena.fighting());
        assertNull(manager.arena.lastResult());
        var ordinary = squad(ASSAULT, false);
        for (var e : List.of(squad(ASSAULT, true), squad(OVERWATCH, true), ordinary)) manager.squads.put(e.id, e);
        assertEquals(2, manager.count());
        var list = manager.save(new CompoundTag(), null).getList("squads", Tag.TAG_COMPOUND);
        assertEquals(1, list.size());
        assertEquals(ordinary.id, list.getCompound(0).getUUID("id"));
    }

    @Test void resultReportsLostAndSurvivingMembersWithStableFields() {
        var red = squad(ASSAULT, true);
        var blue = squad(OVERWATCH, true);
        var fallen = red.members.values().iterator().next();
        fallen.shots = 9;
        fallen.reloads = 1;
        var manager = new SquadManager();
        manager.lost(null, red, fallen.id, true);
        manager.lost(null, red, fallen.id, true);
        red.members.values().iterator().next().shots = 4;
        red.confirmedHits = 3;
        blue.withdrawn = true;
        var snapshot = new ArenaRules.Snapshot(1, 12.5, 2, 19, false, true, 102, 2400);
        String line = ArenaDirector.report(red, blue, snapshot, ArenaRules.evaluate(snapshot));
        assertEquals("redDoctrine=assault blueDoctrine=overwatch winner=RED_WIN ticks=102 redAlive=1 blueAlive=2 "
                + "redHealth=12.50 blueHealth=19.00 redShots=13 blueShots=0 redHits=3 blueHits=0 "
                + "redReloads=1 blueReloads=0 redWithdrawn=false blueWithdrawn=true redId=" + red.code() + " blueId=" + blue.code(), line);
    }

    @Test void naturalClockWaitsAFullIntervalAndNeverReplaysMissedRolls() {
        var clock = new NaturalEncounterDirector.Clock();
        assertFalse(clock.due(0, 1200));
        assertFalse(clock.due(1199, 1200));
        assertTrue(clock.due(1200, 1200));
        assertFalse(clock.due(1200, 1200));
        assertTrue(clock.due(12000, 1200));
        assertFalse(clock.due(12001, 1200));
        assertFalse(clock.due(50, 1200));
        assertTrue(clock.due(1250, 1200));
    }

    @Test void operatorPreferenceReplacesButNeverAddsASpecialistSlot() {
        for (var d : TacticalDoctrine.values()) for (var role : List.of(Role.CAPTAIN, Role.MACHINE_GUNNER, Role.SNIPER)) {
            for (int seed : new int[]{1, 2048}) {
                var roles = SquadDeployment.roles(d, 4, 7, role, new Random(seed));
                assertEquals(7, roles.size());
                assertEquals(List.of(role), roles.stream().filter(Role::isSpecial).toList());
                if (role == Role.CAPTAIN) assertEquals(2, roles.indexOf(role));
                assertTrue(SquadDeployment.roles(d, 2, 7, role, new Random(seed)).stream().noneMatch(Role::isSpecial));
            }
        }
        assertEquals(List.of(Role.BOUNTY_HUNTER), SquadDeployment.roles(ASSAULT, 4, 7, Role.BOUNTY_HUNTER, null));
    }

    @Test void doctrineChangesOrdersAndSpacingButRespectsCloseThreat() {
        var assault = DoctrineCatalog.profile(ASSAULT);
        var line = DoctrineCatalog.profile(LINE_INFANTRY);
        var support = DoctrineCatalog.profile(FIRE_SUPPORT);
        var watch = DoctrineCatalog.profile(OVERWATCH);
        assertEquals(OrderType.FLANK, SquadTactics.doctrineOrder(assault, 0));
        assertEquals(OrderType.FLANK, SquadTactics.doctrineOrder(line, 1));
        assertEquals(OrderType.SUPPRESS, SquadTactics.doctrineOrder(support, 1));
        assertEquals(OrderType.OVERWATCH, SquadTactics.doctrineOrder(watch, 0));
        assertTrue(GunnerBrain.preferredRange(assault, TacticAdvisor.MID) < GunnerBrain.preferredRange(line, TacticAdvisor.MID));
        assertTrue(GunnerBrain.preferredRange(watch, TacticAdvisor.MID) > GunnerBrain.preferredRange(support, TacticAdvisor.MID));
        assertTrue(GunnerBrain.preferredRange(assault, TacticAdvisor.AGAINST_CLOSE) >= TacticAdvisor.AGAINST_CLOSE.preferredRangeBlocks());
    }

    @Test void commandTreeSurvivesRegistrationTwiceAndRetainsLegacyEndpoints() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        SquadCommands.register(dispatcher);
        SquadCommands.register(dispatcher);
        var root = dispatcher.getRoot().getChild("tacztactical");
        var spawn = root.getChild("squad").getChild("spawn");
        assertNotNull(spawn.getCommand());
        var size = spawn.getChild("players").getChild("requestedSize");
        assertNotNull(size.getChild("doctrine").getCommand());
        for (var role : List.of("captain", "sniper", "machine_gunner")) {
            assertNotNull(size.getChild(role).getCommand());
            assertNotNull(size.getChild(role).getChild("doctrine").getCommand());
        }
        assertNotNull(root.getChild("bounty").getChild("spawn").getCommand());
        for (var cmd : List.of("status", "stop", "result")) assertNotNull(root.getChild("arena").getChild(cmd).getCommand());
        var start = root.getChild("arena").getChild("start").getChild("redDoctrine").getChild("blueDoctrine");
        assertNotNull(start.getCommand());
        assertNotNull(start.getChild("players").getChild("requestedSize").getCommand());
    }

    @Test void bothLanguagesContainAllDoctrinesAndArenaFeedback() throws IOException {
        var en = language("en_us");
        var zh = language("zh_cn");
        assertEquals(en.keySet(), zh.keySet());
        for (var d : TacticalDoctrine.values()) assertTrue(en.has("doctrine.tacztactical." + d.id()));
        for (var key : List.of("start", "stop", "status", "result", "inactive", "no_result", "failure")) {
            assertTrue(zh.has("message.tacztactical.command.arena." + key));
        }
    }

    private static JsonObject language(String name) throws IOException {
        try (var stream = DoctrineRuntimeTest.class.getResourceAsStream("/assets/tacztactical/lang/" + name + ".json")) {
            assertNotNull(stream);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
