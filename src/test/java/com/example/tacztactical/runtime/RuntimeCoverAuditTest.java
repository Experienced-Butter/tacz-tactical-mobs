package com.example.tacztactical.runtime;

import com.example.tacztactical.core.BeliefField;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.core.terrain.BattlefieldPlanner;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import com.example.tacztactical.core.terrain.TerrainRouter;
import com.example.tacztactical.core.terrain.TerrainSurface;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.Shot;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Witnesses for RUNTIME_COVER_AUDIT.md. These exercise the inputs on either side of the
 * runtime seams, not a fake ServerLevel or a simulated TaCZ. No live ammunition or entities. */
class RuntimeCoverAuditTest {
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Point EAST = new Point(10.5, 65.62, .5), WEST = new Point(-9.5, 65.62, .5);

    private static Field walls(boolean west) {
        return new Field() {
            @Override public boolean hard(int x, int y, int z) {
                return z == 0 && y >= 64 && y <= 65 && (x == 1 || west && x == -1);
            }
            @Override public boolean walkable(Foot f) { return f.y() == 64 && !hard(f.x(), f.y(), f.z()); }
        };
    }

    @Test void aValidDryDeploymentCanHaveNoInitialSightPair() {
        int n = 73;
        var kinds = new Kind[n * n];
        int[] heights = new int[kinds.length];
        Arrays.fill(kinds, Kind.GROUND);
        Arrays.fill(heights, 64);
        var excluded = new BitSet(kinds.length);
        excluded.set(0, kinds.length); // constrain the fixture to exactly two three-member sites
        for (int z = 26; z <= 46; z++) heights[z * n + 36] = 67; // walk around either end
        for (int x : new int[] {26, 46}) for (int z : new int[] {34, 36, 38}) {
            excluded.clear(z * n + x);
            heights[z * n + x + Integer.signum(x - 36)] = 67;
        }
        var map = TerrainSurface.build(n, n, -36, -36, kinds, heights, new BitSet());
        var site = BattlefieldPlanner.plan(map, 3, excluded).orElseThrow();
        var field = new Field() {
            @Override public boolean hard(int x, int y, int z) { return y < map.height(x + 36, z + 36); }
            @Override public boolean walkable(Foot f) { return map.ground(f.x() + 36, f.z() + 36); }
        };
        for (var a : site.red()) for (var b : site.blue()) {
            assertTrue(map.dryConnected(map.index(a.x(), a.z()), map.index(b.x(), b.z())));
            var from = new Foot(a.x() - 36, a.height(), a.z() - 36);
            var to = new Foot(b.x() - 36, b.height(), b.z() - 36);
            assertEquals(Sight.BLOCKED, CoverTactics.ray(field, from.at(1.62), to.at(1.62)));
        }
    }

    @Test void arrivalAndOcclusionAreDifferentPredicatesEvenTwoCentimetresApart() {
        var field = walls(false);
        var enemy = new Point(10.5, 65.62, 10.3);
        assertEquals(Status.SAFE, CoverTactics.assess(field, HIDE, List.of(enemy)).status());
        var feet = new Vec3(.5, 64, .52);
        assertTrue(PeekController.arrived(feet, HIDE));
        assertEquals(Sight.CLEAR, CoverTactics.ray(field, CoverCoordinator.point(feet.add(0, 1.62, 0)), enemy));
        assertEquals(Sight.CLEAR, CoverTactics.ray(field, CoverCoordinator.point(feet.add(0, 1.10, 0)), enemy));
    }

    @Test void expiredPrimaryDoesNotMakeTheObservedRearShooterDisappear() {
        var reports = new CoverCoordinator();
        var front = new UUID(1, 1);
        var rear = new UUID(1, 2);
        reports.remember(front, EAST, 0);
        reports.remember(rear, WEST, 81);
        assertTrue(reports.ordered(front, 81).isEmpty(), "No valid shooting target");
        var stillKnown = reports.ordered(rear, 81);
        assertEquals(List.of(WEST), stillKnown);
        assertEquals(Status.SAFE, CoverTactics.assess(walls(false), HIDE, List.of(EAST)).status());
        assertEquals(Status.COMPROMISED, CoverTactics.assess(walls(false), HIDE, List.of(EAST, WEST)).status());
    }

    @Test void oppositeFacesCanProtectTheSameCellButReverseItsPeekSide() {
        var field = walls(true);
        var oldPeek = CoverTactics.peeks(field, HIDE, List.of(EAST), Role.RIFLEMAN).getFirst();
        var reverse = CoverTactics.peeks(field, HIDE, List.of(WEST), Role.RIFLEMAN).stream()
                .filter(p -> p.feet().equals(oldPeek.feet())).findFirst().orElseThrow();
        assertNotEquals(oldPeek.side(), reverse.side());
        assertNotEquals(CoverTactics.assess(field, HIDE, List.of(EAST)).face(),
                CoverTactics.assess(field, HIDE, List.of(WEST)).face());
        assertEquals(Sight.CLEAR, CoverTactics.ray(field, oldPeek.feet().at(1.62), WEST));
    }

    @Test void rangeAtHideIsNotRangeAtTheFiringPosition() {
        double range = FireControl.range(Role.SHOTGUNNER);
        var enemy = new Point(.5 + range, 65.62, .5);
        assertEquals(range, CoverCoordinator.range(HIDE, enemy));
        var peeks = CoverTactics.peeks(walls(false), HIDE, List.of(enemy), Role.SHOTGUNNER);
        assertFalse(peeks.isEmpty());
        assertTrue(peeks.stream().allMatch(p -> CoverCoordinator.range(p.feet(), enemy) > range));
    }

    @Test void aShortDryDiagonalCanRequireMoreThanSixteenCardinalSteps() {
        Kind[] kinds = new Kind[100];
        Arrays.fill(kinds, Kind.GROUND);
        var map = new TerrainMap(10, 10, -12, -16, kinds, new int[100], new int[100]);
        var route = TerrainRouter.find(map, 0, 0, 9, 9).orElseThrow();
        assertTrue(route.dry());
        assertEquals(9 * Math.sqrt(2), route.cost(), 1e-8);
        assertTrue(route.cost() < 16);
        assertEquals(-1, CoverField.distances(map, new Foot(-12, 0, -16))[map.index(9, 9)],
                "The allocation BFS uses a distinct cardinal-step budget");
    }

    @Test void blockedClueProvidesNoScoutDestinationEvenWhenDryNeighborsExist() {
        for (Kind kind : List.of(Kind.HAZARD, Kind.CLIFF, Kind.BLOCKED)) {
            var belief = new BeliefField(5, 5, 0);
            belief.setTerrain(2, 2, kind);
            belief.setCoverage(2, 2, 1);
            belief.observe(2, 2, .95, 0);
            assertEquals(150, belief.advance(60, 150));
            assertTrue(belief.scoutCandidate().isEmpty());
            assertFalse(belief.passable(2, 2));
            assertTrue(belief.passable(1, 2));
        }
    }

    @Test void continuedLackOfReadinessHasNoImplicitTimeoutInThePureCycle() {
        var state = PeekCycle.hidden(0);
        var unready = new PeekCycle.Input(true, false, false, true, false, false, false, Status.SAFE);
        for (int t = 1; t <= 640; t++) {
            var step = PeekCycle.tick(state, t, unready);
            assertEquals(PeekCycle.Action.HOLD, step.action());
            state = step.state();
        }
        assertEquals(PeekCycle.Phase.HIDDEN, state.phase());
        assertEquals(0, state.shots());
    }

    @Test void allRoleBudgetsConsumeOnlySuccessAndRetractOnTheExactLastTick() {
        var ready = new PeekCycle.Input(true, false, true, true, false, false, false, Status.SAFE);
        var clear = new PeekCycle.Input(false, true, true, true, true, false, false, Status.SAFE);
        for (var role : Role.values()) for (boolean suppress : List.of(true, false)) {
            var budget = PeekCycle.Budget.forRole(role, suppress);
            int limit = FireControl.burstLimit(role, suppress, budget.maxShots());
            var start = PeekCycle.tick(PeekCycle.hidden(0, budget), 24, ready);
            var state = PeekCycle.tick(start.state(), 25, clear).state();
            for (int i = 1; i <= limit; i++) {
                int tick = 26 + (i - 1) * 2;
                var permit = PeekCycle.tick(state, tick, clear);
                assertEquals(PeekCycle.Action.FIRE, permit.action());
                var outcome = FireControl.outcome(Shot.SUCCESS, i, limit);
                var shot = PeekCycle.shot(permit.state(), tick, outcome == FireControl.Outcome.LAST_SHOT);
                assertEquals(i, shot.state().shots());
                assertEquals(i == limit ? PeekCycle.Action.MOVE_BACK : PeekCycle.Action.HOLD, shot.action());
                assertNotEquals(PeekCycle.Action.FIRE, PeekCycle.tick(shot.state(), tick, clear).action());
                state = shot.state();
            }
        }
    }
}
