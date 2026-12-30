package com.example.tacztactical.review.pvp;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise the actual manager load/save boundary without a server, registries or changed access modifiers. */
class SquadSaveIsolationTest {
    private static CompoundTag record(long n) {
        CompoundTag e = new CompoundTag();
        e.putUUID("id", new UUID(0, n));
        e.putLong("anchor", 64L);
        e.putString("state", "ENGAGED");
        e.putString("targetKind", "SQUAD");
        e.putUUID("rival", new UUID(0, n + 1));
        e.putUUID("target", new UUID(1, n + 1));
        e.putString("doctrine", "assault");
        e.putInt("size", 1);
        var member = new CompoundTag();
        member.putUUID("id", new UUID(1, n));
        member.putString("role", "RIFLEMAN");
        var members = new ListTag();
        members.add(member);
        e.put("members", members);
        return e;
    }

    private static ListTag reload(CompoundTag... records) throws ReflectiveOperationException {
        var root = new CompoundTag();
        var squads = new ListTag();
        squads.addAll(List.of(records));
        root.put("squads", squads);
        var load = Class.forName("com.example.tacztactical.runtime.SquadManager")
                .getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class);
        load.setAccessible(true);
        SavedData restored = (SavedData) load.invoke(null, root, null);
        return restored.save(new CompoundTag(), null).getList("squads", Tag.TAG_COMPOUND);
    }

    private static CompoundTag only(CompoundTag... input) throws ReflectiveOperationException {
        var output = reload(input);
        assertEquals(1, output.size());
        return output.getCompound(0);
    }

    @Test void sessionOnlyRecordCannotClaimTheIdOfALaterRegularSquad() throws Exception {
        var stale = record(1);
        stale.putBoolean("arena", true);
        var normal = record(1);
        normal.putString("doctrine", "overwatch");
        var saved = only(stale, normal);
        assertFalse(saved.getBoolean("arena"));
        assertEquals("overwatch", saved.getString("doctrine"));
    }

    @Test void squadTargetCannotInheritOfflineOrNetherStateFromMixedSave() throws Exception {
        var e = record(1);
        e.putLong("pausedAt", 10);
        e.putLong("waitUntil", 500);
        var people = new ListTag();
        var person = new CompoundTag();
        person.putUUID("id", new UUID(9, 99));
        people.add(person);
        e.put("participants", people);
        var saved = only(e);
        assertEquals(-1, saved.getLong("pausedAt"));
        assertEquals(0, saved.getLong("waitUntil"));
        assertTrue(saved.getList("participants", Tag.TAG_COMPOUND).isEmpty());
        assertEquals(e.getUUID("target"), saved.getUUID("target"));
    }

    @Test void waitingRequiresPlayerModeEvenWithAValidDeadline() throws Exception {
        var invalid = record(1);
        invalid.putString("state", "WAITING");
        invalid.putLong("waitUntil", 500);
        var valid = record(3);
        valid.putString("targetKind", "PLAYER");
        valid.putString("state", "WAITING");
        valid.putLong("waitUntil", 500);
        var saved = only(invalid, valid);
        assertEquals(valid.getUUID("id"), saved.getUUID("id"));
        assertFalse(saved.hasUUID("rival"));
        assertEquals(500, saved.getLong("waitUntil"));
        assertEquals(valid.getUUID("target"), saved.getList("participants", Tag.TAG_COMPOUND).getCompound(0).getUUID("id"));
    }

    @Test void staleTerminalAndSettledRecordsNeverReturnToTheBudget() throws Exception {
        var dead = record(1);
        dead.putString("state", "DEAD");
        var ended = record(2);
        ended.putString("state", "ENDED");
        var settled = record(3);
        settled.putBoolean("settled", true);
        assertTrue(reload(dead, ended, settled).isEmpty());
    }

    @Test void badRoleAndBadStateDoNotAbortLoadingTheNextRecord() throws Exception {
        var role = record(1);
        role.getList("members", Tag.TAG_COMPOUND).getCompound(0).putString("role", "NO_SUCH_ROLE");
        var state = record(2);
        state.putString("state", "NO_SUCH_STATE");
        var valid = record(3);
        assertEquals(valid.getUUID("id"), only(role, state, valid).getUUID("id"));
    }

    @Test void unknownDoctrineDoesNotEraseAnExplicitFactionOrRival() throws Exception {
        var e = record(1);
        e.putUUID("faction", new UUID(55, 1));
        e.putString("doctrine", "legacy_modpack");
        var saved = only(e);
        assertEquals("line_infantry", saved.getString("doctrine"));
        for (String key : List.of("id", "faction", "rival", "target")) assertEquals(e.getUUID(key), saved.getUUID(key));
    }

    @Test void countersAreSanitizedIndependentlyAndStableAcrossTwoReloads() throws Exception {
        var e = record(1);
        e.putInt("confirmedHits", -4);
        e.putInt("lostReloads", -3);
        e.putInt("lostShots", 48);
        var member = e.getList("members", Tag.TAG_COMPOUND).getCompound(0);
        member.putInt("shots", -1);
        member.putInt("reloads", 2);
        var saved = only(e);
        assertEquals(0, saved.getInt("confirmedHits"));
        assertEquals(0, saved.getInt("lostReloads"));
        assertEquals(48, saved.getInt("lostShots"));
        var unit = saved.getList("members", Tag.TAG_COMPOUND).getCompound(0);
        assertEquals(0, unit.getInt("shots"));
        assertEquals(2, unit.getInt("reloads"));
        assertEquals(saved, only(saved));
    }
}
