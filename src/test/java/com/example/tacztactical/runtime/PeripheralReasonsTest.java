package com.example.tacztactical.runtime;

import com.example.tacztactical.runtime.OverwatchOpportunity.Peripheral;
import com.example.tacztactical.runtime.OverwatchOpportunity.PeripheralRejects;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.runtime.OverwatchOpportunity.Peripheral.*;
import static com.example.tacztactical.runtime.OverwatchOpportunity.classifyPeripheral;
import static com.example.tacztactical.runtime.OverwatchOpportunity.peripheral;
import static org.junit.jupiter.api.Assertions.*;

class PeripheralReasonsTest {
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final Vec3 SIDE = new Vec3(12, 0, 0);
    private static final Vec3 PITCHED = new Vec3(0, 1, 1);

    private static void check(Peripheral expected, long watch, Vec3 look, Vec3 delta, double distanceSquared) {
        assertEquals(expected, classifyPeripheral(watch, look, delta, distanceSquared));
        assertEquals(expected == ALLOW, peripheral(watch, look, delta, distanceSquared));
        var counts = new PeripheralRejects();
        assertEquals(expected == ALLOW, peripheral(watch, look, delta, distanceSquared, counts));
        assertEquals(expected == TOO_FAR ? 1 : 0, counts.tooFar);
        assertEquals(expected == BEHIND ? 1 : 0, counts.behind);
        assertEquals(expected == VERTICAL ? 1 : 0, counts.vertical);
        assertEquals(expected == DEGENERATE ? 1 : 0, counts.degenerate);
    }

    @Test void radiusAndBothZeroDotsAreInclusiveButDistanceMustBePositive() {
        check(ALLOW, 0, FORWARD, SIDE, 144);
        check(TOO_FAR, 0, FORWARD, SIDE, Math.nextUp(144.0));
        check(TOO_FAR, 0, FORWARD, SIDE, 144.01);
        check(DEGENERATE, 0, FORWARD, SIDE, 0);
        check(DEGENERATE, 0, FORWARD, SIDE, -1);
    }

    @Test void firstFailedGateWinsEvenWhenSeveralWouldReject() {
        check(NON_WATCH, -1, FORWARD, SIDE, 144);
        check(NON_WATCH, -1, Vec3.ZERO, Vec3.ZERO, 145);
        check(TOO_FAR, 1, Vec3.ZERO, Vec3.ZERO, 145);
        check(DEGENERATE, 1, new Vec3(0, 1, 0), SIDE, 144);
        check(DEGENERATE, 1, PITCHED, new Vec3(0, -5, 0), 25);
        check(BEHIND, 1, PITCHED, new Vec3(5, -2, -1), 30);
    }

    @Test void pitchCannotOverrideRearVetoAndMayVetoAForwardProjection() {
        check(BEHIND, 1, PITCHED, new Vec3(5, 2, -1), 30);
        check(VERTICAL, 1, PITCHED, new Vec3(5, -2, 1), 30);
        check(ALLOW, 1, PITCHED, new Vec3(5, -1, 1), 27);
    }

    @Test void horizontalCutoffIsStrictOnEitherVectorAndEarlierGatesShortCircuit() {
        var edge = new Vec3(.001, 0, 0);
        var above = new Vec3(Math.nextUp(.001), 0, 0);
        assertEquals(1.e-6, edge.horizontalDistanceSqr());
        check(DEGENERATE, 0, edge, FORWARD, 1);
        check(DEGENERATE, 0, FORWARD, edge, 1);
        check(ALLOW, 0, above, FORWARD, 1);
        check(ALLOW, 0, FORWARD, above, 1);
        // Null sentinels expose any extra vector reads on branches the old chain never reached.
        check(NON_WATCH, -1, null, null, 1);
        check(DEGENERATE, 0, null, null, Double.NaN);
        check(TOO_FAR, 0, null, null, Double.POSITIVE_INFINITY);
        check(DEGENERATE, 0, edge, null, 1);
    }

    @Test void bothEntryPointsMatchThePreDiagnosticExpressionAcrossFloatingPointEdges() {
        var vectors = new Vec3[]{FORWARD, SIDE, PITCHED, Vec3.ZERO, new Vec3(.001, 0, 0),
                new Vec3(Math.nextUp(.001), 0, 0), new Vec3(1, -2, -1),
                new Vec3(0, Double.NaN, 1), new Vec3(Double.POSITIVE_INFINITY, 0, 1)};
        var distances = new double[]{Double.NaN, Double.NEGATIVE_INFINITY, -0.0, 0.0, Double.MIN_VALUE,
                1, Math.nextDown(144.0), 144, Math.nextUp(144.0), Double.POSITIVE_INFINITY};
        for (long watch : new long[]{-1, 0, Long.MAX_VALUE}) {
            for (double d : distances) {
                for (var look : vectors) for (var delta : vectors) {
                    // Frozen c6ffcb1 predicate, independent of the implementation's constants and enum.
                    boolean baseline = watch >= 0 && d > 0 && d <= 144
                            && look.horizontalDistanceSqr() > 1.e-6 && delta.horizontalDistanceSqr() > 1.e-6
                            && look.x * delta.x + look.z * delta.z >= 0 && look.dot(delta) >= 0;
                    assertEquals(baseline, peripheral(watch, look, delta, d));
                    var counts = new PeripheralRejects();
                    assertEquals(baseline, peripheral(watch, look, delta, d, counts));
                    assertEquals(!baseline && watch >= 0 ? 1 : 0,
                            counts.tooFar + counts.behind + counts.vertical + counts.degenerate);
                }
            }
        }
    }

    @Test void scanAccumulatesRejectionsOnlyAndDoesNotCarryThemForward() {
        var counts = new PeripheralRejects();
        assertFalse(peripheral(1, FORWARD, SIDE, 145, counts));
        assertFalse(peripheral(1, FORWARD, SIDE, 146, counts));
        assertFalse(peripheral(1, FORWARD, new Vec3(0, 0, -6), 36, counts));
        assertTrue(peripheral(1, FORWARD, SIDE, 144, counts));
        assertEquals(2, counts.tooFar);
        assertEquals(1, counts.behind);
        assertEquals(0, counts.vertical + counts.degenerate);
        assertEquals(0, new PeripheralRejects().tooFar);
    }

    @Test void rejectedSidesContinueBeforeHistoryAndOnlyTheThrottledMissEmitsCounts() throws IOException {
        var source = Files.readString(Path.of("src/main/java/com/example/tacztactical/runtime/PersonalThreat.java"));
        int at = -1;
        for (var gate : new String[]{"Sight select(", "new OverwatchOpportunity.PeripheralRejects()", "if (!Perception.visible(",
                "!Perception.inView(look, delta)", "if (side)",
                "if (!OverwatchOpportunity.peripheral(watch, look, delta, p.distanceToSqr(enemy), rejects)) continue;",
                "peripheral++;", "detectable++;", "if (scan) history.put(", "contacts.add(", "if (next == null)",
                "watch >= 0 && scan && now >= nextScanTrace", "nextScanTrace = now + 16;", "\"TEAM_WATCH_NO_PICK\"",
                "\"peripheral\", peripheral", "\"sideFar\", rejects.tooFar", "\"sideBack\", rejects.behind",
                "\"sideVert\", rejects.vertical", "\"sideDeg\", rejects.degenerate"}) {
            at = source.indexOf(gate, at + 1);
            assertTrue(at >= 0, gate);
        }
        assertEquals(source.indexOf("\"TEAM_WATCH_NO_PICK\""), source.lastIndexOf("\"TEAM_WATCH_NO_PICK\""));
    }
}
