package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.TeamSnapshot.Destination;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static com.example.tacztactical.runtime.TeamPhaseDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryRelayGeometryTest {
    private record Wall(int hole) implements Field {
        public boolean known(int x, int y, int z) { return true; }
        public boolean hard(int x, int y, int z) { return x == 1 && z != hole; }
        public boolean walkable(Foot f) { return true; }
    }

    @Test void sevenBlockAdvanceRequiresAnUnbrokenScreenAgainstEveryThreat() {
        var start = new Vec3(.5, 64, .5);
        var end = start.add(0, 0, 7);
        var focus = new Point(30.5, 65.62, 12.5);
        var dest = new Destination(new Foot(0, 64, 7), Math.hypot(30, 5), eta(start.distanceTo(end)), true);
        assertTrue(dest.etaTicks() > MAX_ETA);
        assertTrue(stepCost(SAFE, RELAY, dest, segmentExposure(new Wall(-1), start, end, List.of(focus))));
        assertFalse(stepCost(SAFE, RELAY, dest, segmentExposure(new Wall(4), start, end, List.of(focus))));
        var tangent = new Point(12.5, 65.62, 4);
        assertTrue(outsideThreats(start, start, List.of(tangent)) && outsideThreats(end, end, List.of(tangent)));
        assertFalse(stepCost(SAFE, RELAY, dest, segmentExposure(new Wall(-1), start, end, List.of(focus, tangent))));
        assertFalse(stepCost(SAFE, RELAY, dest, segmentExposure(new Wall(-1), start, end, List.of())));
    }

    @Test void relayCompetesOnAdvancingScoreBeforeLateralAndEmergencyFallbacks() {
        assertEquals(recoveryRank(FORWARD), recoveryRank(RELAY));
        assertTrue(recoveryRank(RELAY) < recoveryRank(REPOSITION));
        assertTrue(recoveryRank(REPOSITION) < recoveryRank(SEEK_COVER));
        assertTrue(eta(7.43) > stepMaxEta(SAFE, RELAY));
        assertTrue(eta(3) > stepMaxEta(EXPOSED, SEEK_COVER));
    }
}
