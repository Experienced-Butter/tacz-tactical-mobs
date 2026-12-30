package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.situation.ImpactBearing;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SituationOptimizationTest {
    private static final UUID FRONT = new UUID(0, 0);
    private static final UUID FLANK = new UUID(0, 1);
    private static final Point EAST = new Point(20, 65.62, 0);
    private static final Point WEST = new Point(-20, 65.62, 0);
    private record Report(UUID id, Point eye, int tick) {}

    @Test void defensiveGeometryMatchesRebuildingEveryTickUnderChurn() {
        var coordinator = new CoverCoordinator();
        Map<UUID, Report> reports = new HashMap<>();
        int builds = 0;
        for (int now = 0; now < 600; now++) {
            int tick = now;
            coordinator.remember(FRONT, EAST, now);
            reports.put(FRONT, new Report(FRONT, EAST, now));
            if (now % 6 == 0) {
                UUID id = new UUID(0, 1 + now / 6 % 13);
                Point eye = now % 30 == 0 ? EAST : new Point(-10, 65.62, now % 17);
                coordinator.remember(id, eye, now);
                reports.put(id, new Report(id, eye, now));
            }
            // Independent baseline: delete by age, then sort every refresh and deduplicate coordinates.
            reports.values().removeIf(r -> tick - r.tick > (FRONT.equals(r.id) ? 80 : 48));
            var expected = reports.values().stream().sorted(Comparator.comparing((Report r) -> !FRONT.equals(r.id))
                            .thenComparing(Comparator.comparingInt(Report::tick).reversed()).thenComparing(Report::id))
                    .map(Report::eye).distinct().toList();
            var before = coordinator.threats;
            coordinator.refreshReports(FRONT, null, -1, now);
            assertEquals(expected, coordinator.threats);
            assertTrue(coordinator.knows(FRONT, now));
            assertFalse(coordinator.knows(FRONT, now + 1));
            if (before != coordinator.threats) builds++;
        }
        System.out.println("snapshot baseline=600 publishedLists=" + builds + " contentMismatches=0");
        assertTrue(builds < 250);
    }

    @Test void sameTickFlankTargetSwitchAndClockRollbackInvalidateGeometry() {
        var c = new CoverCoordinator();
        c.remember(FRONT, EAST, 0);
        c.refreshReports(FRONT, null, -1, 40);
        var old = c.threats;
        c.remember(FRONT, EAST, 40);
        c.refreshReports(FRONT, null, -1, 40);
        assertSame(old, c.threats);
        c.remember(FLANK, WEST, 40);
        c.refreshReports(FRONT, null, -1, 40);
        assertEquals(List.of(EAST, WEST), c.threats);
        c.refreshReports(FLANK, null, -1, 40);
        assertEquals(List.of(WEST, EAST), c.threats);
        assertFalse(c.knows(FRONT, 40));
        c.refreshReports(FLANK, null, -1, 39);
        assertTrue(c.threats.isEmpty());
        assertFalse(c.knows(FLANK, 39));
    }

    @Test void snapshotReuseNeitherExtendsNorShortensRealSightLifetimes() {
        var c = new CoverCoordinator();
        c.remember(FRONT, EAST, 0);
        c.remember(FLANK, WEST, 0);
        int hardPrimary = 0, hardFlank = 0;
        for (int tick = 0; tick < 150; tick++) {
            c.refreshReports(FRONT, null, -1, tick);
            if (c.knows(FRONT, tick)) hardPrimary++;
            if (c.threats.contains(WEST)) hardFlank++;
        }
        assertEquals(81, hardPrimary);
        assertEquals(49, hardFlank);
        assertTrue(c.threats.isEmpty());
    }

    @Test void onlyHistoricalBearingCanRefineTheSameTwelveBlockSearchRing() {
        Vec3 victim = new Vec3(20, 64, -20);
        Vec3 prior = victim.add(30, 27, 10);
        Vec3 raw = victim.add(12, 0, 0);
        for (long seenAt : new long[]{-1, 0, 60, 101}) {
            assertEquals(raw, Perception.impactClue(victim, 0, prior, seenAt, 100));
        }
        assertEquals(raw, Perception.impactClue(victim, 0, null, 80, 100));
        assertEquals(raw, Perception.impactClue(victim, 0, victim.add(-20, 1, 5), 80, 100));
        assertEquals(raw, Perception.impactClue(victim, 0, victim.add(2, 1, .5), 80, 100));
        Vec3 refined = Perception.impactClue(victim, 0, prior, 80, 100);
        assertEquals(12, refined.distanceTo(victim), 1e-10);
        assertEquals(victim.y, refined.y);
        assertTrue(refined.z > victim.z);
        for (int degree = -22; degree <= 22; degree++) {
            int sector = ImpactBearing.sector(Math.toRadians(degree));
            assertEquals(refined, Perception.impactClue(victim, sector, prior, 80, 100));
        }
    }
}
