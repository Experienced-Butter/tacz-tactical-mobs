package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.HitTracker;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WeaponKnowledge;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server thread only. Neither the encounter nor its members retain level/entity references. */
final class Encounter {
    static final int NETHER_WAIT = 200;
    static final int OFFLINE_RETENTION = 20 * 60 * 60 * 24;
    final UUID id;
    final Vec3 anchor;
    final int initialSize;
    final Map<UUID, Member> members = new LinkedHashMap<>();
    final Set<UUID> participants = new LinkedHashSet<>();
    final HitTracker hits = new HitTracker();
    UUID target, captain;
    CombatState state = CombatState.PATROL;
    Vec3 lastSeen, clue, rear;
    long seenAt = -1, alertUntil, searchUntil, waitUntil, pausedAt = -1, withdrawUntil;
    long threatUntil, nextOrder, holdUntil;
    boolean settled, lostSpecialist, unloadPending;
    CommandState command;
    WeaponKnowledge reports;
    int orderIndex, leg;
    Vec3 scoutPoint, proposedRear;
    int checkedRoutes;

    Encounter(UUID id, Vec3 anchor, int initialSize) {
        this.id = id;
        this.anchor = anchor;
        this.initialSize = initialSize;
    }

    Member add(UUID uuid, Role role) {
        Member member = new Member(uuid, role, members.size());
        members.put(uuid, member);
        if (role == Role.CAPTAIN) captain = uuid;
        return member;
    }

    boolean paused() { return pausedAt >= 0; }
    boolean waiting() { return state == CombatState.WAITING; }
    boolean withdrawing() { return state == CombatState.WITHDRAWING; }
    String code() { return id.toString().substring(0, 6); }

    void engage(UUID player, long now) {
        if (paused() || waiting() || state == CombatState.ENDED) return;
        if (!player.equals(target)) {
            target = player;
            lastSeen = clue = null;
            seenAt = -1;
            clearOrders();
            reports = new WeaponKnowledge(player);
            for (Member m : members.values()) {
                m.forgetContact();
                m.local = new WeaponKnowledge(player);
            }
        }
        participants.add(player);
        if (!withdrawing()) state = CombatState.ENGAGED;
        alertUntil = now + 20;
        searchUntil = now + (captain == null ? 180 : 300);
    }

    void patrol() {
        target = null;
        state = CombatState.PATROL;
        reports = null;
        clearOrders();
        lastSeen = clue = rear = null;
        alertUntil = searchUntil = waitUntil = withdrawUntil = 0;
        seenAt = -1;
        participants.clear();
        for (Member m : members.values()) {
            hits.removeMember(m.id);
            m.local = null;
            m.warned = false;
            m.fallback = null;
            m.fallbackUntil = m.hurtUntil = 0;
            m.forgetContact();
        }
    }

    void suspend(long now) {
        if (paused()) return;
        pausedAt = now;
        interrupt();
    }

    void resume(long now) {
        if (!paused()) return;
        long delta = Math.max(0, now - pausedAt);
        if (waiting()) waitUntil += delta;
        alertUntil += delta;
        searchUntil += delta;
        for (Member m : members.values()) {
            if (m.missingSince >= 0) m.missingSince += delta;
        }
        pausedAt = -1;
    }

    void enterNether(long now, int waitTicks) {
        if (waiting()) return;
        interrupt();
        state = CombatState.WAITING;
        waitUntil = now + (waitTicks > 0 ? waitTicks : NETHER_WAIT);
    }

    void returnHome(long now) {
        if (!waiting() || paused() || now >= waitUntil) return;
        waitUntil = 0;
        state = CombatState.ENGAGED;
        alertUntil = now + 20;
        searchUntil = now + 180;
        for (Member m : members.values()) m.missingSince = -1;
    }

    void clearOrders() {
        command = null;
        scoutPoint = proposedRear = null;
        checkedRoutes = 0;
        nextOrder = threatUntil = holdUntil = 0;
    }

    private void interrupt() {
        unloadPending = false;
        clearOrders();
        if (withdrawing()) {
            state = CombatState.SEARCH;
            rear = null;
            withdrawUntil = 0;
        }
        for (Member m : members.values()) m.forgetContact();
    }

    /** The key is scoped to this squad and shooter. Pellets can arrive on different ticks. */
    HitTracker.Result hit(Member m, WeaponCategory category, long firedAt, long now) {
        long trigger = firedAt >= 0 && firedAt <= now ? firedAt : now;
        var result = hits.recordHit(target, m.id, m.role, category, trigger, now);
        m.hurtUntil = now + 40;
        if (result.escalated() && !withdrawing()) {
            if (captain != null) {
                threatUntil = now + 80;
                nextOrder = now + 4;
            }
            m.nextMove = now;
            m.relocateUntil = now + 22;
        }
        return result;
    }

    static final class Member {
        final UUID id;
        final Role role;
        final int slot;
        MovementState movement = MovementState.WALK;
        WeaponKnowledge local;
        Vec3 sight, fallback;
        long sightAt = -1, aimSince = -1, nextShot, nextMove, hurtUntil, relocateUntil, fallbackUntil;
        long perceptionTask, missingSince = -1, nextDraw, nextGuard;
        double targetSpeed, visibility = 1;
        int burst, shots, reloads, playerCursor;
        boolean warned, needsDraw, aiming, prone;

        Member(UUID id, Role role, int slot) {
            this.id = id;
            this.role = role;
            this.slot = slot;
        }

        void forgetContact() {
            sight = null;
            sightAt = aimSince = -1;
            targetSpeed = 0;
            visibility = 1;
            burst = 0;
            nextMove = relocateUntil = 0;
        }
    }
}
