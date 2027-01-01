package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCapacity;
import com.example.tacztactical.core.WeaponKnowledge;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Coarse positions suffice across restarts. Never persist fire authorization, orders or entity objects. */
final class EncounterCodec {
    private EncounterCodec() {}

    static CompoundTag write(Encounter e) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", e.id);
        tag.putUUID("faction", e.faction);
        tag.putString("targetKind", e.targetKind.name());
        if (e.rival != null) tag.putUUID("rival", e.rival);
        tag.putBoolean("arena", e.arena);
        tag.putString("doctrine", e.doctrine.id());
        tag.putInt("confirmedHits", e.confirmedHits);
        tag.putInt("lostShots", e.lostShots);
        tag.putInt("lostReloads", e.lostReloads);
        tag.putInt("size", e.initialSize);
        tag.putString("state", e.state.name());
        if (e.target != null) tag.putUUID("target", e.target);
        position(tag, "anchor", e.anchor);
        position(tag, "contact", e.lastSeen);
        position(tag, "clue", e.clue);
        position(tag, "rear", e.rear);
        tag.putLong("seenAt", e.seenAt);
        tag.putLong("alertUntil", e.alertUntil);
        tag.putLong("searchUntil", e.searchUntil);
        tag.putLong("waitUntil", e.waitUntil);
        tag.putLong("pausedAt", e.pausedAt);
        tag.putLong("withdrawUntil", e.withdrawUntil);
        tag.putLong("threatUntil", e.threatUntil);
        tag.putLong("holdUntil", e.holdUntil);
        tag.putInt("leg", e.leg);
        tag.putBoolean("settled", e.settled);
        tag.putBoolean("lostSpecialist", e.lostSpecialist);
        ListTag participants = new ListTag();
        for (UUID id : e.participants) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            participants.add(t);
        }
        tag.put("participants", participants);
        ListTag members = new ListTag();
        for (Encounter.Member m : e.members.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", m.id);
            t.putString("role", m.role.name());
            t.putBoolean("warned", m.warned);
            t.putLong("nextShot", m.nextShot);
            t.putInt("shots", m.shots);
            t.putLong("missingSince", m.missingSince);
            t.putInt("reloads", m.reloads);
            position(t, "fallback", m.fallback);
            t.putLong("fallbackUntil", m.fallbackUntil);
            members.add(t);
        }
        tag.put("members", members);
        return tag;
    }

    static Encounter read(CompoundTag tag) {
        Vec3 anchor = position(tag, "anchor");
        if (anchor == null || !tag.hasUUID("id") || tag.getBoolean("settled")) return null;
        ListTag members = tag.getList("members", Tag.TAG_COMPOUND);
        boolean arena = tag.getBoolean("arena"); // Absent on old saves: keep the ordinary squad cap.
        int maximum = (arena ? SquadCapacity.LARGE_BATTLE : SquadCapacity.LEGACY).maximum();
        if (members.isEmpty() || members.size() > maximum) return null;
        int size = Math.clamp(tag.getInt("size"), members.size(), maximum);
        UUID id = tag.getUUID("id");
        UUID faction = tag.hasUUID("faction") ? tag.getUUID("faction") : id;
        var doctrine = TacticalDoctrine.byId(tag.getString("doctrine")).orElse(TacticalDoctrine.defaultDoctrine());
        Encounter e = new Encounter(id, anchor, size, faction, doctrine, arena);
        e.confirmedHits = Math.max(0, tag.getInt("confirmedHits"));
        e.lostShots = Math.max(0, tag.getInt("lostShots"));
        e.lostReloads = Math.max(0, tag.getInt("lostReloads"));
        if ("SQUAD".equals(tag.getString("targetKind"))) e.targetKind = Encounter.TargetKind.SQUAD;
        if (!e.playerMode() && tag.hasUUID("rival")) e.rival = tag.getUUID("rival");
        e.state = CombatState.valueOf(tag.getString("state"));
        if (!e.playerMode() && (e.rival == null || id.equals(e.rival) || e.state == CombatState.WAITING)) return null;
        if (e.state == CombatState.ENDED || e.state == CombatState.DEAD) return null;
        if (tag.hasUUID("target")) {
            e.target = tag.getUUID("target");
            e.reports = new WeaponKnowledge(e.target);
            if (e.playerMode()) e.participants.add(e.target);
        } else if (e.state != CombatState.PATROL && e.state != CombatState.ALERT) return null;
        e.lastSeen = position(tag, "contact");
        e.clue = position(tag, "clue");
        e.rear = position(tag, "rear");
        e.seenAt = tag.getLong("seenAt");
        e.alertUntil = tag.getLong("alertUntil");
        e.searchUntil = tag.getLong("searchUntil");
        e.waitUntil = e.playerMode() ? tag.getLong("waitUntil") : 0;
        e.pausedAt = e.playerMode() && tag.contains("pausedAt") ? tag.getLong("pausedAt") : -1;
        if (e.target == null && e.paused() || e.waiting() && e.waitUntil <= 0) return null;
        e.withdrawUntil = tag.getLong("withdrawUntil");
        e.threatUntil = tag.getLong("threatUntil");
        e.holdUntil = tag.getLong("holdUntil");
        e.leg = Math.clamp(tag.getInt("leg"), 0, 320);
        if (e.withdrawing() && (e.rear == null || e.withdrawUntil <= 0)) return null;
        e.lostSpecialist = tag.getBoolean("lostSpecialist");
        for (Tag entry : tag.getList("participants", Tag.TAG_COMPOUND)) {
            CompoundTag person = (CompoundTag) entry;
            if (e.playerMode() && person.hasUUID("id")) e.participants.add(person.getUUID("id"));
        }
        for (Tag entry : members) {
            CompoundTag t = (CompoundTag) entry;
            if (!t.hasUUID("id") || e.members.containsKey(t.getUUID("id"))) return null;
            Role role = Role.valueOf(t.getString("role"));
            if (role == Role.CAPTAIN && e.captain != null) return null;
            Encounter.Member m = e.add(t.getUUID("id"), role);
            m.needsDraw = true;
            m.warned = t.getBoolean("warned");
            m.nextShot = t.getLong("nextShot");
            m.shots = Math.max(0, t.getInt("shots"));
            m.reloads = Math.max(0, t.getInt("reloads"));
            m.missingSince = t.contains("missingSince") ? t.getLong("missingSince") : -1;
            m.fallback = position(t, "fallback");
            m.fallbackUntil = t.getLong("fallbackUntil");
            if (e.target != null) m.local = new WeaponKnowledge(e.target);
        }
        return e;
    }

    private static void position(CompoundTag tag, String key, Vec3 vec) {
        if (vec != null) tag.putLong(key, BlockPos.containing(vec).asLong());
    }

    private static Vec3 position(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_LONG) ? Vec3.atBottomCenterOf(BlockPos.of(tag.getLong(key))) : null;
    }
}
