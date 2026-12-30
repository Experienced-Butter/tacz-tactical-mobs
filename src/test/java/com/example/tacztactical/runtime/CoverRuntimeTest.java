package com.example.tacztactical.runtime;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.Shot;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.runtime.FireControl.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class CoverRuntimeTest {
    private static final UUID MAIN = new UUID(0, 1), SIDE = new UUID(0, 2);
    private static final Point FRONT = new Point(10.5, 65.62, .5), BACK = new Point(-5.5, 65.62, .5);
    private static final Foot HIDE = new Foot(0, 64, 0);

    private static Field wall(boolean gap) {
        return new Field() {
            @Override public boolean hard(int x, int y, int z) { return x == 1 && z == 0 && y >= 64 && y <= 65; }
            @Override public boolean walkable(Foot f) { return !gap || f.z() != 1; }
        };
    }

    @Test void firstReportIsPrimaryAndNewerFlankerInvalidatesTheHide() {
        var reports = new CoverCoordinator();
        reports.remember(MAIN, FRONT, 3);
        assertEquals(Status.SAFE, CoverTactics.assess(wall(false), HIDE, reports.ordered(MAIN, 4)).status());
        reports.remember(SIDE, BACK, 5);
        reports.remember(SIDE, FRONT, 4);
        reports.remember(new UUID(0, 3), BACK, 6);
        var threats = reports.ordered(MAIN, 7);
        assertEquals(List.of(FRONT, BACK), threats);
        assertEquals(Status.COMPROMISED, CoverTactics.assess(wall(false), HIDE, threats).status());
        assertTrue(reports.ordered(MAIN, 84).isEmpty());
    }

    @Test void noPrimaryMeansNoSelectionAndFreshSideReportsAreBounded() {
        var reports = new CoverCoordinator();
        for (int i = 2; i < 14; i++) reports.remember(new UUID(0, i), new Point(i, 65, 10), i);
        assertTrue(reports.ordered(MAIN, 14).isEmpty());
        reports.remember(MAIN, FRONT, 1);
        var threats = reports.ordered(MAIN, 14);
        assertEquals(8, threats.size());
        assertEquals(FRONT, threats.getFirst());
        assertEquals(new Point(13, 65, 10), threats.get(1));
    }

    @Test void relayBelongsOnlyToAnActualAssault() {
        for (Role role : Role.values()) {
            assertEquals(role == Role.ASSAULTER, CoverCoordinator.purpose(role, OrderType.FLANK, 20, true) == Purpose.RELAY);
            assertNull(CoverCoordinator.purpose(role, OrderType.WITHDRAW_TEAM, 20, true));
        }
        assertNull(CoverCoordinator.purpose(Role.ASSAULTER, OrderType.SCOUT, 18, true));
        assertEquals(Purpose.STATION, CoverCoordinator.purpose(Role.ASSAULTER, OrderType.FLANK, 6, true));
        assertEquals(Purpose.ADVANCE, CoverCoordinator.purpose(Role.SHOTGUNNER, OrderType.HOLD, 19, false));
        assertEquals(Purpose.STATION, CoverCoordinator.purpose(Role.MACHINE_GUNNER, OrderType.SUPPRESS, 20, false));
    }

    @Test void noReverseRelayOrUnsupportedRange() {
        var runner = new Member("run", Role.ASSAULTER, HIDE, Purpose.RELAY);
        assertTrue(CoverCoordinator.travel(runner, new Foot(-3, 64, 0), FRONT, 3) < 0);
        assertEquals(4, CoverCoordinator.travel(runner, new Foot(4, 64, 0), FRONT, 4));
        assertTrue(CoverCoordinator.travel(runner, new Foot(4, 64, 0), FRONT, -1) < 0);
        var close = new Member("close", Role.SHOTGUNNER, HIDE, Purpose.STATION);
        assertTrue(CoverCoordinator.travel(close, new Foot(-5, 64, 0), FRONT, 5) < 0);
    }

    @Test void lineIsAFiniteSegmentWithMarginAndVerticalSeparation() {
        var start = new Vec3(0, 1.6, 0);
        var end = new Vec3(10, 1, 0);
        assertTrue(FireControl.crossesAlly(start, end, new AABB(4, 0, -.2, 4.6, 2, .2)));
        assertTrue(FireControl.crossesAlly(start, end, new AABB(4, 0, .1, 4.6, 2, .6)));
        assertFalse(FireControl.crossesAlly(start, end, new AABB(11, 0, -.2, 12, 2, .2)));
        assertFalse(FireControl.crossesAlly(start, end, new AABB(4, 2, -.2, 4.6, 3, .2)));
    }

    @Test void onlySuccessfulTriggerConsumesOneRoundAndRealLastShotEndsBurst() {
        assertEquals(SHOT, FireControl.outcome(Shot.SUCCESS, 2, 3));
        assertEquals(LAST_SHOT, FireControl.outcome(Shot.SUCCESS, 3, 3));
        assertEquals(LAST_SHOT, FireControl.outcome(Shot.SUCCESS, 1, 1));
        for (Shot result : Shot.values()) if (result != Shot.SUCCESS) {
            assertEquals(result == Shot.COOL_DOWN ? WAIT : END, FireControl.outcome(result, 3, 3));
        }
    }

    @Test void limitsTrackDomainWhileUnassignedMachineGunKeepsThirty() {
        for (Role role : Role.values()) for (boolean suppress : List.of(true, false)) {
            int limit = PeekCycle.Budget.forRole(role, suppress).maxShots();
            assertEquals(limit, FireControl.burstLimit(role, suppress, limit));
        }
        assertEquals(30, FireControl.burstLimit(Role.MACHINE_GUNNER, true, Integer.MAX_VALUE));
        assertEquals(1, FireControl.burstLimit(Role.SNIPER, false, Integer.MAX_VALUE));
    }

    @Test void reachingAnotherHeightOrOnlyTheCellEdgeIsNotArrival() {
        var foot = new Foot(-13, 73, 6);
        assertTrue(PeekController.arrived(new Vec3(-12.55, 73, 6.4), foot));
        assertFalse(PeekController.arrived(new Vec3(-12.5, 74, 6.5), foot));
        assertFalse(PeekController.arrived(new Vec3(-12.99, 73, 6.5), foot));
    }

    @Test void secondPeekCellCannotSkipBrokenRetreatPath() {
        var peek = new Peek(new Foot(0, 64, 2), Side.RIGHT, Stance.STANDING, 1, Tradeoff.PRECISION);
        assertTrue(PeekController.corridor(wall(false), HIDE, peek, List.of(FRONT)));
        assertFalse(PeekController.corridor(wall(true), HIDE, peek, List.of(FRONT)));
    }

    private static TerrainMap map(String... rows) {
        var kinds = String.join("", rows).chars().mapToObj(c -> switch (c) {
            case '#' -> TerrainMap.Kind.BLOCKED;
            case '~' -> TerrainMap.Kind.WATER;
            case '^' -> TerrainMap.Kind.CLIFF;
            default -> TerrainMap.Kind.GROUND;
        }).toArray(TerrainMap.Kind[]::new);
        int[] heights = new int[kinds.length];
        Arrays.fill(heights, 64);
        return new TerrainMap(rows[0].length(), rows.length, -3, -7, kinds, heights, new int[kinds.length]);
    }

    @Test void sharedShortWallAndSeparateTrunkUseDistinctStableReservations() {
        var map = map(".###..#", ".......");
        var segments = CoverField.segments(map);
        assertEquals(segments[1], segments[3]);
        assertNotEquals(segments[1], segments[6]);
        assertEquals(-1, segments[0]);
        assertArrayEquals(segments, CoverField.segments(map));
    }

    @Test void boundedDrySearchPaysTheDetourAndNeverCutsCorners() {
        var map = map(".~.^.", "...^.");
        var start = new Foot(-3, 64, -7);
        var distance = CoverField.distances(map, start);
        assertEquals(4, distance[2]);
        assertEquals(-1, distance[1]);
        assertEquals(-1, distance[4]);
        var longRow = CoverField.distances(map(".................."), start);
        assertEquals(16, longRow[16]);
        assertEquals(-1, longRow[17]);
    }
}
