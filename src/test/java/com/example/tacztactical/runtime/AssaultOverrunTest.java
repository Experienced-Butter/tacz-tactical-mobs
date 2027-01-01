package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.runtime.ThreatPriority.Contact;
import com.example.tacztactical.runtime.ThreatPriority.Sample;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.WeaponCategory.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.HOLD_FIRE;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.STATIONARY;
import static com.example.tacztactical.runtime.OverwatchOpportunity.*;
import static org.junit.jupiter.api.Assertions.*;

class AssaultOverrunTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), SUPPORT = new UUID(0, 3);
    private static final Sample FOCUS = new Sample(35, 110);
    private final OverwatchOpportunity watch = new OverwatchOpportunity();

    private static Assignment order(TeamPhasePlan.Duty duty) {
        return new Assignment(duty, STATIONARY, Optional.empty(), "focus", duty == OVERWATCH ? 0 : 1);
    }

    private static TeamPhasePlan hold(int floor, TeamPhasePlan.Duty second) {
        return new TeamPhasePlan(HOLD_FIRE, 100, 48, floor, Map.of(A.toString(), order(OVERWATCH),
                B.toString(), order(second), SUPPORT.toString(), order(SUPPRESS)));
    }

    private static Contact see(UUID id, double distance, double previous) {
        return new Contact(id, new Sample(distance, 110), new Sample(previous, 106), true);
    }

    @Test void confirmedClosingThreatCanUseSpareMachineGunButCannotSatisfyFormalFloor() {
        var plan = hold(1, OVERWATCH);
        assertTrue(watch.closeAvailable(plan, A, MACHINE_GUNNER, 110));
        assertFalse(watch.available(plan, A, MACHINE_GUNNER, 110));
        assertTrue(usable(MACHINE_GUNNER, MACHINE_GUN, 69, 75));
        assertTrue(TeamPhaseDirector.floorReady(true, true, false, 100, 108L, 110));
        assertEquals(A, close(110, 42, FOCUS, null, -1, List.of(see(A, 23, 24))));
        assertTrue(watch.claim(plan, A));
        for (int i = 0; i < 3; i++) {
            assertTrue(watch.closeAvailable(plan, A, MACHINE_GUNNER, 110 + i * 2));
            watch.fired(false);
        }
        assertFalse(watch.closeAvailable(plan, A, MACHINE_GUNNER, 117));
        assertFalse(watch.available(plan, B, RIFLEMAN, 117));
        assertFalse(plan.assignments().get(A.toString()).activeFire());
        assertEquals(SUPPRESS, plan.assignments().get(SUPPORT.toString()).duty());
        assertEquals(1, plan.minimumFire());
    }

    @Test void spareCannotBorrowItselfOrNominalAssignmentsOrAnOldReceipt() {
        // The constructor itself rejects a nominally uncovered plan; a legal two-gun floor
        // also cannot release either of its two actual support assignments.
        assertThrows(IllegalArgumentException.class, () -> hold(2, OVERWATCH));
        assertFalse(watch.closeAvailable(hold(2, AIMED_FIRE), B, RIFLEMAN, 110));
        assertFalse(watch.closeAvailable(hold(1, AIMED_FIRE), B, RIFLEMAN, 110));
        assertFalse(watch.closeAvailable(hold(1, AIMED_FIRE), SUPPORT, MACHINE_GUNNER, 110));
        assertFalse(watch.closeAvailable(hold(1, RELOAD), A, MACHINE_GUNNER, 110));
        assertFalse(watch.closeAvailable(hold(1, CLOSE_FIRE), A, RIFLEMAN, 110));
        assertFalse(watch.closeAvailable(hold(1, OVERWATCH), A, ASSAULTER, 110));
        assertFalse(TeamPhaseDirector.floorReady(true, true, false, 100, null, 110));
        assertFalse(TeamPhaseDirector.floorReady(true, true, false, 100, 99L, 110));
        assertFalse(TeamPhaseDirector.floorReady(true, false, false, 100, 109L, 110));
        assertFalse(TeamPhaseDirector.floorReady(false, true, false, 100, 109L, 110));
    }

    @Test void interruptedAimDoesNotConsumeOwnerOrBurst() {
        var plan = hold(1, OVERWATCH);
        watch.aiming(plan, A, 110);
        assertFalse(watch.closeAvailable(plan, B, RIFLEMAN, 111));
        assertTrue(watch.closeAvailable(plan, B, RIFLEMAN, 112));
        assertTrue(watch.claim(plan, B));
        watch.fired(false);
        watch.fired(false);
        assertTrue(watch.closeAvailable(plan, B, RIFLEMAN, 122));
        assertFalse(watch.closeAvailable(plan, A, MACHINE_GUNNER, 122));
    }

    @Test void reserveIsPhysicalAndRoleIsNotWeaponAuthority() {
        assertTrue(usable(RIFLEMAN, MID, 11, 30));
        assertFalse(usable(RIFLEMAN, CLOSE, 30, 30));
        assertFalse(usable(MACHINE_GUNNER, UNKNOWN, 75, 75));
        assertFalse(usable(MACHINE_GUNNER, MID, 30, 30));
        assertFalse(usable(MACHINE_GUNNER, MACHINE_GUN, 0, 75));
        assertFalse(usable(MACHINE_GUNNER, MACHINE_GUN, 25, 75));
        assertTrue(usable(MACHINE_GUNNER, MACHINE_GUN, 26, 75));
    }

    @Test void noReportOrFirstSightOrBlockedLaneCanCreateAnUrgentTarget() {
        var near = new Sample(2, 110);
        for (Contact invalid : List.of(new Contact(A, near, null, true),
                new Contact(A, near, new Sample(3, 109), true), new Contact(A, near, new Sample(4, 97), true),
                new Contact(A, near, new Sample(4, 104), false),
                new Contact(A, new Sample(2, 109), new Sample(3, 105), true), see(A, 23, 23), see(A, 30, 32))) {
            assertNull(close(110, 42, FOCUS, null, -1, List.of(invalid)));
        }
        assertNull(close(110, 12, FOCUS, null, -1, List.of(see(A, 13, 14))));
        assertNull(close(110, 42, new Sample(40, 90), null, -1, List.of(see(A, 4, 6))));
        assertNull(close(110, 42, new Sample(6, 110), null, -1, List.of(see(A, 5, 6))));
        assertEquals(A, close(110, 42, FOCUS, null, -1, List.of(see(A, 2, 2))));
    }

    @Test void currentSightingAndHoldHysteresisPreventTickFlipsWithoutTrackingThroughCover() {
        var alternatives = List.of(see(A, 18, 18), see(B, 12, 12));
        assertEquals(A, close(110, 42, FOCUS, A, 108, alternatives));
        assertEquals(B, close(110, 42, FOCUS, A, 90, alternatives));
        assertEquals(B, close(110, 42, FOCUS, A, 108, List.of(see(A, 18, 18), see(B, 4, 5))));
        assertNull(close(110, 42, FOCUS, A, 108, List.of(see(A, 27, 25))));
        assertNull(close(110, 42, FOCUS, A, 108, List.of()));
        assertNull(close(110, 42, FOCUS, A, 108, List.of(new Contact(A, new Sample(8, 110), null, false))));
    }

    @Test void directorRequiresRealFloorAndDoesNotRecordPrivateShotsAsSupport() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/example/tacztactical/runtime/TeamPhaseDirector.java"));
        String path = source.substring(source.indexOf("private boolean spareWatch("), source.indexOf("boolean execute(ServerLevel"));
        for (String required : List.of("covered(level, e, null, now, m.id, FloorUse.LIVE)", "fit(p)",
                "!openReloading(m.id)", "open != null && open.active() != null", "now < m.hurtUntil",
                "m.reloadStarted < 0", "!pinned(m, now)", "OverwatchOpportunity.usable(",
                "!acquire && !m.defence.tracking(", "acquire && ready(m, p, g, now)", "!raised(m, g)"))
            assertTrue(path.contains(required), required);
        assertTrue(source.contains("m.id.equals(omit)"));
        assertTrue(source.contains("omit != null && !floorReady(true, lane, false, plan.issuedAt(), shot, now)"));
        int fire = path.indexOf("FireControl.firePersonal(");
        int success = path.indexOf("if (plan != null && fired(result))", fire);
        assertTrue(fire > 0 && success > fire && path.indexOf("opportunity.claim(") > success
                && path.indexOf("opportunity.fired(") > success);
        for (String forbidden : List.of("recordShot(", "shots.put(", "TEAM_SHOT", "shortRange.fired(", " end(level,"))
            assertFalse(path.contains(forbidden), forbidden);
        assertTrue(source.contains("if (a != null && a.activeFire()) shoot("));
    }

    @Test void sightAndTriggerBothRecheckRealLaneAndTheAdapterStillOwnsSuccess() throws Exception {
        Path runtime = Path.of("src/main/java/com/example/tacztactical/runtime");
        String sight = Files.readString(runtime.resolve("PersonalThreat.java"));
        assertTrue(sight.contains("boolean scan = acquire && Math.floorMod(now + m.slot, 4) == 0"));
        assertTrue(sight.contains("Perception.visible(level, e, p, enemy"));
        assertTrue(sight.contains("FireControl.visiblePoint(level, e, p, enemy.getBoundingBox()"));
        String fire = Files.readString(runtime.resolve("FireControl.java"));
        fire = fire.substring(fire.indexOf("static Outcome firePersonal("));
        int trigger = fire.indexOf("TaczGunAdapter.shoot(");
        for (String gate : List.of("sight.tick() != now", "!e.phase.mayDefend(", "!m.defence.owns(",
                "aimTicks < delay(", "!Perception.visible(", "!lane(level, e, p, sight)",
                "Vec3.directionFromRotation(pitch, yaw)", "boolean suppress = personal == null"))
            assertTrue(fire.indexOf(gate) >= 0 && fire.indexOf(gate) < trigger, gate);
        assertTrue(fire.indexOf("case SUCCESS ->") > trigger);
        assertTrue(fire.indexOf("\"FIRE\"") > fire.indexOf("case SUCCESS ->"));
        assertTrue(fire.contains("if (personal == null && !ShortRangePolicy.shortGun(m.role))"));
    }
}
