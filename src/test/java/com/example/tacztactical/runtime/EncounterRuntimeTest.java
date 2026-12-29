package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise actual state transitions and NBT without launching a game or a player client. */
class EncounterRuntimeTest {
    private final UUID player = UUID.randomUUID(), other = UUID.randomUUID();
    private final Encounter e = new Encounter(UUID.randomUUID(), new Vec3(-2.5, 64, 3.5), 5);
    private final Encounter.Member rifle = e.add(UUID.randomUUID(), Role.RIFLEMAN);

    @Test void sameVolleyAcrossTicksAndMembersCountsOnceButAdjacentLaunchesCountSeparately() {
        var leader = e.add(UUID.randomUUID(), Role.CAPTAIN);
        e.engage(player, 10);
        assertEquals(1, e.hit(rifle, WeaponCategory.MID, 10, 11).hits());
        assertFalse(e.hit(rifle, WeaponCategory.MID, 10, 11).counted());
        assertFalse(e.hit(leader, WeaponCategory.MID, 10, 14).counted());
        assertEquals(2, e.hit(rifle, WeaponCategory.MID, 11, 14).hits());
        assertTrue(e.hit(rifle, WeaponCategory.MID, 12, 15).escalated());
        assertEquals(19, e.nextOrder);
        assertEquals(95, e.threatUntil);
        assertEquals(37, rifle.relocateUntil);
        assertEquals(0, leader.relocateUntil);
    }

    @Test void threatIsLocalWithoutCommanderAndIndependentBetweenSquads() {
        Encounter second = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var victim = second.add(UUID.randomUUID(), Role.ASSAULTER);
        e.engage(player, 1);
        second.engage(player, 1);
        assertTrue(e.hit(rifle, WeaponCategory.SNIPER, 2, 3).escalated());
        assertTrue(second.hit(victim, WeaponCategory.SNIPER, 2, 3).escalated());
        assertEquals(25, rifle.relocateUntil);
        assertEquals(0, e.threatUntil);
        assertEquals(0, e.nextOrder);
        assertNull(e.command);
    }

    @Test void changeOfTargetForgetsIntelligenceWithoutForgettingParticipants() {
        e.engage(player, 10);
        e.command = new CommandState(OrderType.SCOUT, 10, 11, 40);
        e.scoutPoint = e.proposedRear = rifle.sight = e.lastSeen = Vec3.ZERO;
        e.threatUntil = e.nextOrder = 50;
        rifle.aimSince = 10;
        var oldReport = rifle.local;
        e.engage(other, 12);
        assertEquals(Set.of(player, other), e.participants);
        assertNull(e.lastSeen);
        assertNull(e.command);
        assertNull(e.scoutPoint);
        assertNull(e.proposedRear);
        assertNull(rifle.sight);
        assertNotSame(oldReport, rifle.local);
        assertEquals(-1, rifle.aimSince);
        assertEquals(0, e.threatUntil);
        assertEquals(0, e.nextOrder);
    }

    @Test void offlineTimeFreezesNetherDeadlineAcrossSaveAndRepeatedEvents() {
        e.engage(player, 10);
        e.enterNether(20, 83);
        e.enterNether(22, 900);
        e.suspend(30);
        e.suspend(55);
        Encounter restored = EncounterCodec.read(EncounterCodec.write(e));
        assertNotNull(restored);
        assertEquals(30, restored.pausedAt);
        assertEquals(103, restored.waitUntil);
        restored.engage(other, 100);
        assertEquals(player, restored.target);
        assertTrue(restored.waiting());
        restored.resume(130);
        restored.resume(150);
        assertEquals(203, restored.waitUntil);
        restored.returnHome(202);
        assertEquals(CombatState.ENGAGED, restored.state);
        assertEquals(0, restored.waitUntil);
    }

    @Test void waitingDeadlineIsExclusiveAndInvalidDurationFallsBack() {
        e.engage(player, 1);
        e.enterNether(4, 0);
        assertEquals(204, e.waitUntil);
        e.returnHome(204);
        assertTrue(e.waiting());
    }

    @Test void logoutCancelsWithdrawalAndPausesSearchNotFreshSight() {
        e.engage(player, 100);
        e.state = CombatState.WITHDRAWING;
        e.rear = rifle.sight = e.anchor;
        e.unloadPending = true;
        e.withdrawUntil = 330;
        rifle.missingSince = 95;
        e.suspend(110);
        assertFalse(e.unloadPending);
        assertFalse(e.withdrawing());
        assertNull(e.rear);
        assertNull(rifle.sight);
        assertFalse(e.settled);
        e.resume(500);
        assertEquals(CombatState.SEARCH, e.state);
        assertEquals(670, e.searchUntil);
        assertEquals(485, rifle.missingSince);
    }

    @Test void persistenceRestoresRosterAndAmmoTimingNotLiveAimOrScheduledCallbacks() {
        var leader = e.add(UUID.randomUUID(), Role.CAPTAIN);
        var sniper = e.add(UUID.randomUUID(), Role.SNIPER);
        e.engage(player, 100);
        e.participants.add(other);
        e.command = new CommandState(OrderType.SUPPRESS, 100, 105, 165);
        e.threatUntil = 170;
        sniper.sight = sniper.fallback = e.anchor;
        sniper.warned = true;
        sniper.shots = 4;
        sniper.reloads = 3;
        sniper.fallbackUntil = 130;
        sniper.nextShot = 155;
        sniper.perceptionTask = 42;
        sniper.aimSince = 98;
        Encounter copy = EncounterCodec.read(EncounterCodec.write(e));
        assertNotNull(copy);
        assertEquals(e.anchor, copy.anchor);
        assertEquals(leader.id, copy.captain);
        assertEquals(5, copy.initialSize);
        assertEquals(3, copy.members.size());
        assertEquals(e.participants, copy.participants);
        assertEquals(170, copy.threatUntil);
        assertNull(copy.command);
        var member = copy.members.get(sniper.id);
        assertTrue(member.warned);
        assertTrue(member.needsDraw);
        assertEquals(4, member.shots);
        assertEquals(3, member.reloads);
        assertEquals(155, member.nextShot);
        assertEquals(e.anchor, member.fallback);
        assertEquals(130, member.fallbackUntil);
        assertEquals(0, member.perceptionTask);
        assertEquals(-1, member.aimSince);
        assertNull(member.sight);
        member.forgetContact();
        assertTrue(member.warned);
        copy.patrol();
        assertFalse(member.warned);
        assertNull(member.fallback);
        assertTrue(copy.participants.isEmpty());
    }

    @Test void corruptOrAlreadySettledRecordsCannotRespawn() {
        var tag = EncounterCodec.write(e);
        var members = tag.getList("members", Tag.TAG_COMPOUND);
        members.add(members.getCompound(0).copy());
        assertNull(EncounterCodec.read(tag));
        e.settled = true;
        assertNull(EncounterCodec.read(EncounterCodec.write(e)));
        e.settled = false;
        e.engage(player, 100);
        e.state = CombatState.WITHDRAWING;
        e.withdrawUntil = 300;
        assertNull(EncounterCodec.read(EncounterCodec.write(e)));
        e.state = CombatState.WAITING;
        assertNull(EncounterCodec.read(EncounterCodec.write(e)));
    }

    @Test void arrivalRequiresSeparationFromPursuerAndMustPrecedeDeadline() {
        e.engage(player, 100);
        e.state = CombatState.WITHDRAWING;
        e.rear = e.anchor.add(14, 0, 0);
        e.withdrawUntil = 300;
        e.lastSeen = e.rear;
        e.seenAt = 110;
        assertFalse(SquadTactics.disengaged(e, 129));
        assertTrue(SquadTactics.disengaged(e, 130));
        e.lastSeen = e.anchor;
        assertTrue(SquadTactics.disengaged(e, 111));
        e.unloadPending = true;
        assertFalse(SquadTactics.disengaged(e, 112));
        e.unloadPending = false;
        assertFalse(SquadTactics.disengaged(e, 300));
    }

    @Test void idleViewIsDirectionalOutsidePointBlankRange() {
        Vec3 look = new Vec3(0, 0, 1);
        assertTrue(Perception.inView(look, new Vec3(4, 0, 8)));
        assertFalse(Perception.inView(look, new Vec3(0, 0, -8)));
        assertFalse(Perception.inView(look, new Vec3(8, 0, 1)));
        assertTrue(Perception.inView(look, new Vec3(0, 0, -2)));
    }

    @Test void gunIdsMapToCoreCategoriesRatherThanTheSharedItem() {
        assertEquals(WeaponCategory.SNIPER, Perception.classify("tacz:m700"));
        assertEquals(WeaponCategory.MACHINE_GUN, Perception.classify("tacz:m249"));
        assertEquals(WeaponCategory.MID, Perception.classify("tacz:m4a1"));
        assertEquals(WeaponCategory.CLOSE, Perception.classify("tacz:m1014"));
        assertEquals(WeaponCategory.UNKNOWN, Perception.classify("tacz:modern_kinetic_gun"));
        assertEquals(WeaponCategory.UNKNOWN, Perception.classify(null));
    }
}
