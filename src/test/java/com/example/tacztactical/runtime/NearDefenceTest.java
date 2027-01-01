package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.runtime.ThreatPriority.Contact;
import com.example.tacztactical.runtime.ThreatPriority.Sample;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NearDefenceTest {
    private static final UUID CAPTAIN = new UUID(0, 1), FOCUS = new UUID(0, 2), CONTACT = new UUID(0, 3);
    private static final Vec3 NORTH = new Vec3(0, 0, -1);

    @Test void sideAndVeryNearRearOnlyExtendFreeGunObservation() {
        assertTrue(NearDefence.turn(-1, Role.RIFLEMAN, true, NORTH, new Vec3(12, 0, 0), 144));
        assertTrue(NearDefence.turn(-1, Role.CAPTAIN, true, NORTH, new Vec3(0, 0, 6), 36));
        assertFalse(NearDefence.turn(-1, Role.RIFLEMAN, true, NORTH, new Vec3(0, 0, 6.1), 37.21));
        assertFalse(NearDefence.turn(-1, Role.MACHINE_GUNNER, true, NORTH, new Vec3(13, 0, 0), 169));
        assertFalse(NearDefence.turn(-1, Role.RIFLEMAN, true, NORTH, new Vec3(26, 0, 0), 676));
        assertFalse(NearDefence.turn(100, Role.RIFLEMAN, true, NORTH, new Vec3(0, 0, 2), 4));
        assertFalse(NearDefence.turn(-1, Role.SHOTGUNNER, true, NORTH, new Vec3(0, 0, 2), 4));
        assertFalse(NearDefence.turn(-1, Role.RIFLEMAN, false, NORTH, new Vec3(0, 0, 2), 4));
        assertFalse(NearDefence.turn(-1, Role.RIFLEMAN, true, NORTH, new Vec3(0, 1, 0), 1));
    }

    @Test void twoSafeNearSamplesBeatFarFocusButOneOrOldOrBlockedDoesNot() {
        Sample sight = new Sample(6, 120, true), before = new Sample(6.5, 116, true);
        Contact confirmed = new Contact(CONTACT, sight, before, true);
        assertTrue(NearDefence.verified(confirmed, null, 120, 40));
        assertEquals(CONTACT, ThreatPriority.choose(120, 40, new Sample(43, 120), null, -1, List.of(confirmed)));
        assertFalse(NearDefence.verified(new Contact(CONTACT, sight, null, true), null, 120, 40));
        assertFalse(NearDefence.verified(new Contact(CONTACT, sight, new Sample(6, 107), true), null, 120, 40));
        assertFalse(NearDefence.verified(new Contact(CONTACT, sight, new Sample(6, 119), true), null, 120, 40));
        assertFalse(NearDefence.verified(new Contact(CONTACT, sight, new Sample(18, 116), true), null, 120, 40));
        assertFalse(NearDefence.verified(new Contact(CONTACT, sight, before, false), CONTACT, 120, 40));
        assertFalse(NearDefence.verified(confirmed, CONTACT, 121, 40));
        assertFalse(NearDefence.verified(confirmed, CONTACT, 120, 5));
        assertFalse(NearDefence.verified(new Contact(CONTACT, new Sample(13, 120), before, true), CONTACT, 120, 40));
    }

    @Test void onlyMatureOutOfRangeSpareCanUseFailedFloorAndItCannotCreateOne() {
        assertTrue(NearDefence.stranded(10, 43, 40, false, false));
        assertFalse(NearDefence.stranded(9, 43, 40, false, false));
        assertFalse(NearDefence.stranded(10, 40, 40, false, false));
        assertFalse(NearDefence.stranded(10, Double.POSITIVE_INFINITY, 40, false, false));
        assertFalse(NearDefence.stranded(10, 43, 40, true, false));
        assertFalse(NearDefence.stranded(10, 43, 40, false, true));
        assertFalse(TeamPhaseDirector.floorReady(true, false, true, 100, 109L, 110));
        assertFalse(TeamPhaseDirector.floorReady(true, true, false, 100, null, 110));
        assertFalse(OverwatchOpportunity.usable(Role.RIFLEMAN, WeaponCategory.MID, 0, 30));
        assertFalse(LeaderlessAdvance.equipped(Role.RIFLEMAN, WeaponCategory.MID, false, true, 30, false, 110, 109, 8));
    }

    @Test void r43ThirdDecisionPermitsOnlyActualRangeTransferUntilNextRetry() {
        var window = new NoPlanWindow();
        boolean survey = false;
        for (int t = 30517; t <= 30532; t++) {
            window.tick(t, CAPTAIN, FOCUS, null, null, true, t == 30517 || t == 30522 || t == 30527);
            boolean allowed = window.earlyTransfer(t, CAPTAIN, FOCUS, null, 43, 40);
            assertEquals(t >= 30527 && t < 30532, allowed, "tick " + t);
            assertFalse(window.allows(t, CAPTAIN, FOCUS, null));
            assertFalse(window.earlyTransfer(t, CAPTAIN, FOCUS, null, 39, 40));
            assertFalse(window.earlyTransfer(t, CAPTAIN, CONTACT, null, 43, 40));
            // 30527 + slot 1 = 30528, a real 8-tick survey boundary.
            survey |= allowed && LeaderlessAdvance.wave(Role.RIFLEMAN, t, 1);
        }
        assertTrue(survey);
        assertEquals("RUN", LeaderlessAdvance.transferMode().name());
    }

    @Test void noFreeTickOrTransientFailureBecomesMovementAuthority() {
        for (int fail : new int[]{1, 2, 3}) {
            var window = new NoPlanWindow();
            for (int t = 0; t <= 16; t++) {
                window.tick(t, CAPTAIN, FOCUS, null, null, t != 7, t % 5 == 0 && t / 5 < fail);
                assertFalse(window.earlyTransfer(t, CAPTAIN, FOCUS, null, 43, 40));
            }
        }
    }

    @Test void wiringUsesCurrentLoadedSightAndBothLaneChecksWithoutFormalWrites() throws Exception {
        Path root = Path.of("src/main/java/com/example/tacztactical/runtime");
        var director = Files.readString(root.resolve("TeamPhaseDirector.java"));
        var path = director.substring(director.indexOf("private boolean spareWatch("), director.indexOf("boolean execute(ServerLevel"));
        for (String gate : List.of("!opportunity.closeAvailable(", "e.cover.observed(e.target, now, FRESH)",
                "m.id, FloorUse.LIVE)", "NearDefence.stranded(", "scope == WatchScope.NORMAL && fullRangeWatch(",
                "!sight.peripheral()", "!e.playerMode()", "!e.reactingToFirstContact(now)", "fit(p)",
                "g.loadedRounds() <= 0", "!raised(m, g)", "g.shootCooldownMs() <= 0", "now >= m.nextShot"))
            assertTrue(path.contains(gate), gate);
        for (String write : List.of("shots.put(", "TEAM_SHOT", "recordShot(", "shortRange.fired(", "DAMAGE"))
            assertFalse(path.contains(write), write);
        var scan = Files.readString(root.resolve("PersonalThreat.java"));
        int visible = scan.indexOf("if (!Perception.visible("), turn = scan.indexOf("NearDefence.turn("),
                lane = scan.indexOf("FireControl.visiblePoint("), verify = scan.indexOf("NearDefence.verified(");
        assertTrue(visible > 0 && turn > visible && lane > turn && verify > lane && verify < scan.indexOf("contacts.add("));
        var perception = Files.readString(root.resolve("Perception.java"));
        assertTrue(perception.contains("level.hasChunksAt(") && perception.contains("mob.hasLineOfSight(enemy)"));
        var trigger = Files.readString(root.resolve("FireControl.java"));
        assertTrue(trigger.contains("!e.phase.mayDefend(level, e, m, p, now, sight)"));
        assertTrue(trigger.contains("!lane(level, e, p, sight)") && trigger.contains("!lane(level, e, p, p.getEyePosition()"));
    }
}
