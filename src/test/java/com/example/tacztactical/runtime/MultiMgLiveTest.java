package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.runtime.MachineGunCoordinator.Peer;
import com.example.tacztactical.runtime.ThreatPriority.Contact;
import com.example.tacztactical.runtime.ThreatPriority.Sample;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Deterministic decision boundaries. No simulated TaCZ success or world sight receipt. */
class MultiMgLiveTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);
    private static final UUID X = new UUID(1, 1), Y = new UUID(1, 2), TEAM = new UUID(2, 1);
    private final Encounter e = new Encounter(TEAM, Vec3.ZERO, 7, X, TacticalDoctrine.defaultDoctrine(), true);
    private final MachineGunCoordinator board = e.phase.machineGuns;
    private final Encounter.Member a = e.add(A, Role.MACHINE_GUNNER), b = e.add(B, Role.MACHINE_GUNNER);
    private final Sample focus = new Sample(40, 100, false);

    MultiMgLiveTest() {
        e.rival = new UUID(2, 2);
        e.target = new UUID(1, 3);
        a.needsDraw = b.needsDraw = false;
    }

    @Test void twoLowBeltsOneStartsAndOneKeepsTheLaneUntilDeadline() {
        assertTrue(FireControl.optionalMgWindow(e, a, 24, 75, true));
        assertTrue(FireControl.optionalMgWindow(e, b, 18, 75, true));
        assertFalse(board.delayService(A, 100, 24, false, List.of(new Peer(B, Vec3.ZERO, false, true))));
        board.reloadStarted(A);
        a.reloadStarted = 100;
        assertFalse(MachineGunCoordinator.availableForService(e, a, true));
        var busy = List.of(new Peer(A, Vec3.ZERO, true, false));
        assertTrue(board.delayService(B, 100, 18, true, busy));
        assertTrue(board.delayService(B, 111, 16, false, busy));
        assertFalse(board.delayService(B, 112, 16, true, busy));
        assertFalse(board.delayService(B, 120, 16, false, busy));
        assertEquals(0, b.reloads);
        assertEquals(0, b.shots);
    }

    @Test void fieldVetoRemainsIndependentAndEmptyNeverWaits() {
        assertFalse(FieldReload.required(12, 75, true, false, true));
        var other = List.of(new Peer(A, Vec3.ZERO, false, false));
        assertTrue(FireControl.optionalMgWindow(e, b, 12, 75, true));
        assertTrue(board.delayService(B, 10, 12, true, other));
        assertFalse(FireControl.optionalMgWindow(e, b, 0, 75, true));
        assertFalse(board.delayService(B, 11, 0, true, other));
        assertTrue(FieldReload.required(0, 75, false, true, true));
    }

    @Test void oldMatchAndBoundaryRemainAboveWindowAndBurstCannotBePreempted() {
        for (int used : new int[]{1, 2, 8, 15, 18, 23, 32, 50})
            assertFalse(FireControl.optionalMgWindow(e, b, 75 - used, 75, true));
        assertFalse(FireControl.optionalMgWindow(e, b, 24, 75, false));
        b.burst = 1;
        assertFalse(FireControl.optionalMgWindow(e, b, 24, 75, true));
    }

    private static Contact contact(UUID id, double distance) {
        return new Contact(id, new Sample(distance, 100, false), new Sample(distance, 96, false), true);
    }

    private UUID split(List<Contact> samples) {
        UUID original = ThreatPriority.chooseLocal(b.role, 100, 52, focus, null, -1, samples);
        return PersonalThreat.distribute(e, b, original, 100, 52, focus, false, samples);
    }

    @Test void sameScanCanSplitBeforeAnyShotWithoutManufacturingPressure() {
        var pair = List.of(contact(X, 15), contact(Y, 17));
        assertEquals(X, split(pair));
        board.selected(A, X, 100);
        assertEquals(Y, split(pair));
        assertFalse(board.recent(A, X, 100, 6));
        assertFalse(board.stagger(B, X, 100, List.of(new Peer(A, Vec3.ZERO, false, true))));
        assertEquals(0, e.shots());
    }

    @Test void watchUsesItsOwnConfirmationAndRangeInsteadOfLocalEnvelope() {
        var far = List.of(contact(X, 32), contact(Y, 35));
        board.selected(A, X, 99);
        assertNull(split(far));
        UUID first = OverwatchOpportunity.choose(100, 52, null, far);
        assertEquals(X, first);
        assertEquals(Y, PersonalThreat.distribute(e, b, first, 100, 52, focus, true, far));
        assertEquals(X, PersonalThreat.distribute(e, b, first, 100, 34, focus, true, far));
    }

    @Test void noSpareHiddenStalePeripheralAndUnconfirmedCannotReplaceOriginal() {
        board.fired(A, X, 94);
        var original = contact(X, 15);
        assertEquals(X, split(List.of(original)));
        for (var bad : List.of(new Contact(Y, new Sample(17, 100, false), null, true),
                new Contact(Y, new Sample(17, 100, false), focus, false),
                new Contact(Y, new Sample(17, 99, false), new Sample(17, 95, false), true),
                new Contact(Y, new Sample(17, 100, true), new Sample(17, 96, true), true),
                contact(Y, 25), contact(e.target, 17))) assertEquals(X, split(List.of(original, bad)));
        assertEquals(X, split(List.of(contact(X, 12), contact(Y, 17))));
    }

    @Test void selectionExpiresAndCannotOutlivePeerAvailabilityOrOverrideSquadFocus() {
        var samples = List.of(contact(X, 15), contact(Y, 17));
        board.selected(A, X, 98);
        assertEquals(X, split(samples));
        board.selected(A, X, 99);
        assertEquals(Y, split(samples));
        a.reloadStarted = 100;
        assertEquals(X, split(samples));
        a.reloadStarted = -1;
        e.target = X;
        assertEquals(X, split(samples));
        e.target = null;
        board.selected(A, null, 100);
        assertEquals(X, split(samples));
    }

    @Test void noMachineGunOrSingleGunHasNoCoordination() {
        board.selected(A, X, 100);
        e.members.remove(A);
        assertFalse(FireControl.optionalMgWindow(e, b, 8, 75, true));
        assertEquals(X, split(List.of(contact(X, 15), contact(Y, 17))));
        e.members.remove(B);
        var rifle = e.add(C, Role.RIFLEMAN);
        assertFalse(FireControl.optionalMgWindow(e, rifle, 8, 75, true));
        assertFalse(MachineGunCoordinator.paired(e, rifle));
    }

    @Test void sameSlotSparseRequestsRotateAcrossRepeatedlyOccupiedIntervals() {
        var turns = new MachineGunCoordinator.Turns();
        var winners = new ArrayList<UUID>();
        for (int t = 0; t <= 60; t += 4) {
            for (UUID id : List.of(A, B, C)) {
                boolean due = SupportStation.probeSlot(t % 12 != 0, t, 4, 0, 0);
                if (turns.probe(id, t, due)) winners.add(id);
            }
        }
        assertEquals(List.of(A, B, C, A, B, C), winners);
    }

    @Test void newColumnConflictExcludesBothDirectionsButNotAnUpperFloor() {
        Vec3 feet = new Vec3(8.5, 56, 48.5), report = new Vec3(8.5, 57.6, 107.5);
        var limits = LongGunStandoff.limits(feet, report, 42, new Vec3(11, 56, 50), List.of(), List.of());
        Vec3 old = new Vec3(8.5, 56, 66.5);
        for (int offset : new int[]{0, -5, 5, 100}) {
            var peer = new Peer(A, offset == 100 ? old.add(0, 4, 0) : old.add(0, 0, offset), false, true);
            var peers = List.of(peer);
            String reason = MachineGunCoordinator.conflict(old, report, peers);
            assertEquals(offset == 100 ? null : offset == 0 ? "cell" : "column", reason);
            var route = SupportStation.find(SupportStation.Mode.STALEMATE, feet, feet.add(0, 1.6, 0), report, 42,
                    limits, Function.identity(), goal -> goal.x == 8.5 || goal.x == 12.5,
                    eye -> true, Function.identity(), null, peers);
            assertNotNull(route);
            assertNull(MachineGunCoordinator.conflict(route.goal(), report, peers));
            assertEquals(offset == 100 ? 8.5 : 12.5, route.goal().x);
        }
    }

    @Test void throttleIsPerGunPerKindAndPreservesFirstChangeAndExpiry() {
        assertTrue(board.allowTrace(A, 0, "MG_TARGET_CHECK", null));
        assertTrue(board.allowTrace(A, 0, "MG_TARGET", X));
        assertFalse(board.allowTrace(A, 1, "MG_TARGET", X));
        assertTrue(board.allowTrace(A, 2, "MG_TARGET", Y));
        assertTrue(board.allowTrace(B, 2, "MG_TARGET", Y));
        assertFalse(board.allowTrace(A, 21, "MG_TARGET", Y));
        assertTrue(board.allowTrace(A, 22, "MG_TARGET", Y));
        assertTrue(board.allowTrace(A, 22, "MG_TURN", null));
    }
}
