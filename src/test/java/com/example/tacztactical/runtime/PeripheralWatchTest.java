package com.example.tacztactical.runtime;

import com.example.tacztactical.runtime.ThreatPriority.Contact;
import com.example.tacztactical.runtime.ThreatPriority.Sample;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PeripheralWatchTest {
    private static final UUID SIDE = new UUID(0, 1);
    private static final Sample FAR = new Sample(34, 99);
    private static final Sample FIRST = new Sample(11, 96, true);
    private static final Sample SECOND = new Sample(10, 100, true);
    private static final Contact VERIFIED = new Contact(SIDE, SECOND, FIRST, true);
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final Path RUNTIME = Path.of("src/main/java/com/example/tacztactical/runtime");

    @Test void sideContactIsCloseWatchOnlyAndNeedsAnotherSightToStartAiming() {
        var delta = new Vec3(10, 0, 0);
        assertFalse(Perception.inView(FORWARD, delta));
        assertFalse(OverwatchOpportunity.peripheral(-1, FORWARD, delta, 100));
        assertTrue(OverwatchOpportunity.peripheral(90, FORWARD, delta, 100));
        assertEquals(SIDE, OverwatchOpportunity.close(100, 42, FAR, null, 0, List.of(VERIFIED)));
        assertNull(OverwatchOpportunity.choose(100, 42, null, List.of(VERIFIED)));
        assertTrue(Perception.inView(new Vec3(1, 0, 0), delta));
        var turned = new Contact(SIDE, new Sample(10, 101), SECOND, true);
        assertEquals(SIDE, OverwatchOpportunity.close(101, 42, FAR, SIDE, 100, List.of(turned)));
        assertNull(OverwatchOpportunity.choose(101, 42, null, List.of(turned)));
    }

    @Test void noNewRearOrLongDistanceAwareness() {
        assertTrue(OverwatchOpportunity.peripheral(90, FORWARD, new Vec3(-12, 0, 0), 144));
        assertFalse(OverwatchOpportunity.peripheral(90, FORWARD, new Vec3(-12.01, 0, 0), 144.2401));
        assertFalse(OverwatchOpportunity.peripheral(90, FORWARD, new Vec3(5, 0, -.01), 25.0001));
        assertFalse(OverwatchOpportunity.peripheral(90, FORWARD, new Vec3(0, 0, -4), 16));
        assertFalse(OverwatchOpportunity.peripheral(90, Vec3.ZERO, new Vec3(7, 0, 0), 49));
        assertTrue(Perception.inView(FORWARD, new Vec3(0, 0, -3))); // existing point-blank rule
    }

    @Test void staleUnsafeOutOfRangeAndUnconfirmedCannotTurnTheGun() {
        for (var invalid : List.of(new Contact(SIDE, SECOND, null, true),
                new Contact(SIDE, SECOND, new Sample(11, 99, true), true),
                new Contact(SIDE, SECOND, new Sample(11, 87, true), true),
                new Contact(SIDE, SECOND, new Sample(43, 96), true),
                new Contact(SIDE, new Sample(10, 99, true), FIRST, true),
                new Contact(SIDE, SECOND, FIRST, false))) {
            assertNull(OverwatchOpportunity.close(100, 42, FAR, null, 0, List.of(invalid)));
        }
        assertNull(OverwatchOpportunity.close(100, 9, FAR, null, 0, List.of(VERIFIED)));
        assertNull(OverwatchOpportunity.close(100, 42, new Sample(34, 87), null, 0, List.of(VERIFIED)));
        assertNull(OverwatchOpportunity.close(100, 42, new Sample(12, 100), null, 0,
                List.of(new Contact(SIDE, new Sample(5, 100, true), FIRST, true))));
        assertFalse(OverwatchOpportunity.spare(0, 30));
    }

    @Test void turnedWatchKeepsExitHysteresisWithoutLendingItToNewOrSideContacts() {
        var edge = new Sample(12, 96, true);
        var turned = new Contact(SIDE, new Sample(12.1, 100), edge, true);
        var side = new Contact(SIDE, new Sample(12.1, 100, true), edge, true);
        assertEquals(SIDE, OverwatchOpportunity.close(100, 42, FAR, SIDE, 96, List.of(turned)));
        assertNull(OverwatchOpportunity.close(100, 42, FAR, null, 96, List.of(turned)));
        assertNull(OverwatchOpportunity.close(100, 42, FAR, SIDE, 96, List.of(side)));
        assertNull(OverwatchOpportunity.close(100, 12, FAR, SIDE, 96, List.of(turned)));
        assertNull(OverwatchOpportunity.choose(100, 42, SIDE, List.of(turned)));
        assertNull(OverwatchOpportunity.close(100, 42, FAR, SIDE, 96,
                List.of(new Contact(SIDE, new Sample(26.1, 100), edge, true))));
    }

    @Test void pitchCannotRevealTheRearDespitePositiveThreeDimensionalDotProduct() {
        var up = new Vec3(0, .8, .6);
        var behind = new Vec3(7, 3, -1);
        assertTrue(up.dot(behind) > 0);
        assertFalse(Perception.inView(up, behind));
        assertFalse(OverwatchOpportunity.peripheral(90, up, behind, behind.lengthSqr()));
        assertFalse(OverwatchOpportunity.peripheral(90, new Vec3(0, 1, 0), behind, behind.lengthSqr()));
    }

    @Test void heldSightDoesNotOscillateOrSurviveLostLane() {
        var rival = new Contact(new UUID(0, 2), new Sample(5, 100, true), new Sample(6, 96, true), true);
        assertEquals(SIDE, OverwatchOpportunity.close(100, 42, FAR, SIDE, 98, List.of(rival, VERIFIED)));
        assertNull(OverwatchOpportunity.close(100, 42, FAR, SIDE, 98,
                List.of(new Contact(SIDE, SECOND, FIRST, false))));
    }

    // Wiring invariants at the Minecraft/TaCZ boundary; these are not a simulated world or a shot.
    @Test void realVisibilityAndSafetyPrecedeHistoryAndTurnPrecedesReceipts() throws IOException {
        ordered("Perception", "static boolean visible(", "canTrace(level, e, mob, enemy, range) && mob.hasLineOfSight(enemy)",
                "enemy.isInvisible()", "level.hasChunksAt(");
        ordered("PersonalThreat", "Sight select(", "history.clear()", "id.equals(e.target)",
                "if (!Perception.visible(", "enemy.getEyePosition()", "!Perception.inView(",
                "!OverwatchOpportunity.peripheral(watch,", "Perception.visibility(", "FireControl.visiblePoint(",
                "if (point == null) continue", "if (scan) history.put(", "OverwatchOpportunity.close(");
        ordered("TeamPhaseDirector", "private boolean spareWatch(", "now < m.hurtUntil", "FloorUse.LIVE",
                "boolean mayDefend(", "fit(p)", "private boolean defend(", "!mayDefend(", "g.loadedRounds() <= 0",
                "!OverwatchOpportunity.usable(", "m.defence.select(", "setLookAt(", "if (sight.peripheral())",
                "m.defence.aimSince = -1", "return true;", "m.defence.aimSince = now", "g.canFire()",
                "g.shootCooldownMs() <= 0", "FireControl.firePersonal(", "fired(result)", "opportunity.claim(", "opportunity.fired(");
        ordered("FireControl", "static Outcome firePersonal(", "!m.defence.owns(", "aimTicks < delay(",
                "!Perception.visible(", "!lane(level, e, p, sight)", "!lane(level, e, p, p.getEyePosition()",
                "TaczGunAdapter.shoot(", "case SUCCESS ->", "m.shots++");
    }

    private static void ordered(String name, String... gates) throws IOException {
        var source = Files.readString(RUNTIME.resolve(name + ".java"));
        int index = -1;
        for (String gate : gates) {
            index = source.indexOf(gate, index + 1);
            assertTrue(index >= 0, name + ": " + gate);
        }
    }
}
