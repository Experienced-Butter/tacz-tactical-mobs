package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static com.example.tacztactical.runtime.SupportStation.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

/** Pure geometry/state regressions for the r63 forward-hold, relay and recovery gaps. */
class R63CoherenceTest {
    private static final UUID CAPTAIN = new UUID(3, 1), FOCUS = new UUID(3, 2);
    private static final Vec3 EYE = new Vec3(0, 1.62, 0);

    private static Vec3 at(double x, double z) { return new Vec3(x, 56, z); }

    private static Field wall(int x1, int x2, int z) {
        return new Field() {
            public boolean hard(int x, int y, int zz) { return x >= x1 && x <= x2 && zz == z && y >= 56 && y < 58; }
            public boolean walkable(Foot f) { return f.y() == 56 && !hard(f.x(), f.y(), f.z()); }
        };
    }

    @Test void r63FrontWallElevenBlocksAheadIsFoundOnlyByTheExtendedFootholdSearch() {
        var field = wall(7, 9, 78);
        var here = new Point(10.51, 56, 67.27);
        var eye = new Point(13.49, 57.62, 108.55);
        assertNull(CoverSide.foothold(field, here, eye, f -> true, f -> false));
        var post = CoverSide.foothold(field, here, eye, f -> true, f -> false, ForwardHold.ACQUIRE_RADIUS);
        assertNotNull(post);
        assertEquals(77, post.z());
        double travel = CoverField.center(post).distanceTo(new Vec3(here.x(), here.y(), here.z()));
        assertTrue(travel > 6 && travel <= ForwardHold.ACQUIRE_RADIUS);
        assertTrue(CoverSide.protectedAt(field, post.at(0), eye));
    }

    @Test void r63ConsolidationHoldsForPivotSupportButReleasesStaggeredOrUnsupportedGaps() {
        assertFalse(new ForwardHold.Risk(false, false, false, false, false, false).consolidate(0, 1));
        assertTrue(new ForwardHold.Risk(false, true, false, false, false, true).consolidate(40, 1));
        assertFalse(new ForwardHold.Risk(false, true, false, false, false, true).consolidate(68, 1));
        assertTrue(new ForwardHold.Risk(false, true, false, false, true, true).consolidate(19, 1));
        assertFalse(new ForwardHold.Risk(false, true, false, false, true, true).consolidate(20, 1));
        assertTrue(new ForwardHold.Risk(false, false, true, false, true, true).consolidate(200, 1));
        assertTrue(new ForwardHold.Risk(true, false, false, false, false, true).consolidate(200, 1));
        assertTrue(new ForwardHold.Risk(false, true, false, true, false, false).consolidate(55, 4));
        assertFalse(new ForwardHold.Risk(false, true, false, true, false, false).consolidate(68, 4));
    }

    @Test void r63RecoveryGapNeedsQuietSustainedContactAndNeverBecomesAnAimPoint() {
        var gap = new SupportStation.Gap();
        var visual = at(8.5, 100.5);
        assertNull(gap.observe(0, CAPTAIN, FOCUS, visual, 0, 4, false));
        for (int t = 1; t <= 40; t++) {
            var point = gap.observe(t, CAPTAIN, FOCUS, null, 0, 4, false);
            if (t < 40) assertNull(point);
            else assertEquals(visual, point);
        }
        assertNull(gap.observe(41, CAPTAIN, FOCUS, null, 0, 4, true));
        assertNull(gap.observe(42, CAPTAIN, FOCUS, null, 0, 4, false));
        var fresh = at(7.5, 99.5);
        assertNull(gap.observe(43, CAPTAIN, FOCUS, fresh, 43, 4, false));
        assertNull(gap.observe(44, CAPTAIN, FOCUS, fresh, 44, 5, false));
        Vec3 recalled = null;
        for (int t = 45; t <= 84; t++) {
            recalled = gap.observe(t, CAPTAIN, FOCUS, null, 43, 5, false);
            if (t < 84) assertNull(recalled);
        }
        assertEquals(fresh, recalled);
        assertNull(gap.observe(92, CAPTAIN, FOCUS, null, 43, 5, false));
        assertNull(gap.observe(93, new UUID(3, 9), FOCUS, null, 43, 5, false));
        assertNull(gap.observe(173, CAPTAIN, FOCUS, null, 43, 5, false));
        assertEquals(visual, SupportStation.lookPoint(RELAY, visual, fresh));
        assertEquals(fresh, SupportStation.lookPoint(RECONTACT, visual, fresh));
        assertTrue(SupportStation.distant(57, 42, true, false, true));
        assertFalse(SupportStation.distant(57, 42, true, true, true));
        assertFalse(SupportStation.distant(57, 42, false, false, true));
        assertFalse(SupportStation.distant(43, 42, true, false, true));
        assertFalse(SupportStation.distant(57, 2, true, false, true));
        assertFalse(SupportStation.distant(Double.NaN, 42, true, false, true));
    }

    @Test void r63RelayLeaseMayRebindMovementButNeverRefreshItsShotOrDeadline() {
        assertTrue(SupportStation.renews(RELAY, 109, true, true, true));
        assertFalse(SupportStation.renews(RELAY, 110, true, true, true));
        assertFalse(SupportStation.renews(RELAY, 30, false, true, false));
        assertFalse(SupportStation.renews(RELAY, 30, true, false, false));
        assertTrue(SupportStation.renews(FOLLOW_SCREEN, 30, true, true, false));
        assertFalse(SupportStation.renews(FOLLOW_SCREEN, 30, true, true, true));
        assertTrue(SupportStation.renews(RECONTACT, 30, true, true, true));
        assertTrue(SupportStation.renews(STALEMATE, 30, true, true, true));
    }

    @Test void r63RecontactRouteStaysBehindAnOccupiedPivotAndPrefersProtectedGround() {
        var feet = at(10.5, 53);
        var report = at(10.5, 100).add(EYE);
        var pivot = at(8.5, 77);
        var limits = LongGunStandoff.limits(feet, report, 42, feet, List.of(pivot), List.of());
        assertTrue(feet.distanceTo(report) > 42);
        Function<Vec3, Vec3> ground = p -> at(Math.floor(p.x) + .5, Math.floor(p.z) + .5);
        var route = SupportStation.find(RECONTACT, feet, feet.add(EYE), report, 42, limits, ground,
                goal -> goal.z() < 72, eye -> true, Function.identity(), pivot);
        assertNotNull(route);
        assertTrue(route.goal().z() < pivot.z());
        assertTrue(route.goal().distanceTo(pivot) >= 2);
        assertTrue(ForwardHold.bounded(route.goal(), pivot, report));
        assertTrue(route.goal().add(EYE).distanceTo(report) <= 41.75);
        // Even when only exposed points beyond the pivot are scored as cover, the guard rejects them.
        var nearPivot = at(8.5, 68);
        var nearLimits = LongGunStandoff.limits(feet, report, 42, feet, List.of(nearPivot), List.of());
        var exposedOnly = SupportStation.find(RECONTACT, feet, feet.add(EYE), report, 42, nearLimits, ground,
                goal -> goal.z() > 67, eye -> true, Function.identity(), nearPivot);
        assertNotNull(exposedOnly);
        assertTrue(exposedOnly.goal().z() <= 67);
        assertTrue(ForwardHold.bounded(exposedOnly.goal(), nearPivot, report));
    }

    @Test void r63FirstSearchStepIsDispatchedOnlyForOneAdjacentDryGroundCell() {
        var from = new BlockPos(4, 56, 10);
        var seen = new AtomicReference<BlockPos>();
        assertFalse(TerrainWalker.issueStep(from, null, p -> true, seen::set));
        assertFalse(TerrainWalker.issueStep(from, from.offset(2, 0, 0), p -> true, seen::set));
        assertFalse(TerrainWalker.issueStep(from, from.offset(1, 2, 0), p -> true, seen::set));
        assertFalse(TerrainWalker.issueStep(from, from.east(), p -> false, seen::set));
        assertNull(seen.get());
        assertTrue(TerrainWalker.issueStep(from, from.east(), p -> p.equals(from.east()), seen::set));
        assertEquals(from.east(), seen.get());
        assertTrue(TerrainWalker.issueStep(from, from.offset(1, 0, 1), p -> true, seen::set));
        assertFalse(TerrainWalker.issueStep(from, from.offset(2, 0, 1), p -> true, seen::set));
        assertFalse(TerrainWalker.issueStep(from, from.above(), p -> true, seen::set));
    }
}
