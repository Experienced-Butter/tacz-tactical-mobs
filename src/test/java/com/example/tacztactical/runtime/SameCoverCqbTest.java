package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.function.Predicate;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.runtime.CoverConflictDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class SameCoverCqbTest {
    private static final Vec3 RED = new Vec3(6.94, 56, 77.07), BLUE = new Vec3(7.59, 56, 80);
    private static final Foot START = new Foot(6, 56, 77), CORNER = new Foot(6, 56, 78);
    private static final HardCell WALL = (x, y, z) -> x >= 7 && x <= 9 && z == 78 && y >= 56 && y <= 57;
    private static final Predicate<Foot> DRY = f -> !WALL.hard(f.x(), f.y(), f.z());

    @Test void r66OppositeFacesSurviveRoundingWithoutExpandingOldContact() {
        double d2 = RED.subtract(BLUE).horizontalDistanceSqr();
        assertEquals(9.0074, d2, 1e-6);
        assertFalse(shared(d2, 0, true, true));
        assertNull(evidence(d2, 0, false, true, true));
        assertTrue(SameCover.opposite(RED, BLUE, WALL));
        assertTrue(SameCover.opposite(BLUE, RED, WALL));
        assertTrue(SameCover.opposite(RED, BLUE.add(0, 1, -.1), WALL));
    }

    @Test void adjacentWallIsNotBetweenBodiesAndDistanceAloneNeverCounts() {
        assertFalse(SameCover.opposite(RED, BLUE, (x,y,z) -> false));
        assertFalse(SameCover.opposite(RED, BLUE, (x,y,z) -> x == 8 && z == 78));
        assertFalse(SameCover.opposite(RED, BLUE.add(0, 1.01, 0), WALL));
        assertFalse(SameCover.opposite(RED, BLUE.add(0, 0, 1), WALL));
        assertFalse(SameCover.opposite(RED, new Vec3(Double.NaN, 56, 80), WALL));
        assertFalse(SameCover.opposite(RED, new Vec3(9.5, 56, 77.8), WALL));
    }

    @Test void uncommandedBothSidesHaveAnIndependentSingleStepNotAFiringOrder() {
        assertTrue(WallSortie.independent(false, false));
        assertTrue(WallSortie.ready(Role.ASSAULTER, true, 29, false, false));
        assertTrue(WallSortie.ready(Role.SHOTGUNNER, true, 1, false, false));
        assertEquals(CORNER, SameCover.exit(START, BLUE, Set.of(), DRY, DRY, WALL));
        assertEquals(new Foot(6, 56, 80), SameCover.exit(new Foot(7, 56, 80), RED, Set.of(), DRY, DRY, WALL));
        assertTrue(decide(null, "captain", team(true, false, "blue", 0)).isEmpty());
    }

    @Test void personalAuthorityCannotOverrideCaptainWithdrawalOrIncapacitation() {
        assertFalse(WallSortie.independent(true, false));
        assertFalse(WallSortie.independent(false, true));
        assertFalse(WallSortie.ready(Role.RIFLEMAN, true, 30, false, false));
        assertFalse(WallSortie.ready(Role.ASSAULTER, false, 30, false, false));
        assertFalse(WallSortie.ready(Role.ASSAULTER, true, 0, false, false));
        assertFalse(WallSortie.ready(Role.ASSAULTER, true, 30, true, false));
        assertFalse(WallSortie.ready(Role.ASSAULTER, true, 30, false, true));
    }

    @Test void anotherReservationOrUnreachableFirstStepVetoesAnOtherwiseClearCorner() {
        var registry = new CoverOccupancy();
        UUID team = UUID.randomUUID(), actor = UUID.randomUUID(), peer = UUID.randomUUID();
        assertTrue(registry.claim(team, peer, null, CORNER, 42));
        Predicate<Foot> reachable = f -> f.equals(CORNER) && registry.free(team, actor, null, f, 42);
        assertNull(SameCover.exit(START, BLUE, Set.of(), reachable, DRY, WALL));
        registry.release(peer, true);
        assertEquals(CORNER, SameCover.exit(START, BLUE, Set.of(), reachable, DRY, WALL));
        assertNull(SameCover.exit(START, BLUE, Set.of(), f -> false, DRY, WALL));
    }

    @Test void noReversalNoEndlessLoopAndNoRunningTowardsAnUnbrokenWall() {
        assertNull(SameCover.exit(START, BLUE, Set.of(CORNER), CORNER::equals, DRY, WALL));
        assertNull(SameCover.exit(START, BLUE, Set.of(CORNER, new Foot(5, 56, 77), new Foot(7, 56, 77)), DRY, DRY, WALL));
        assertNull(SameCover.exit(new Foot(8, 56, 77), new Vec3(8.5,56,80), Set.of(),
                f -> f.z() < 78, f -> f.z() < 78, (x,y,z) -> z == 78));
    }

    @Test void centerOfThreeWideWallRequiresFourFreshStepsAndThenStops() {
        Vec3 enemy = new Vec3(8.5, 56, 80);
        var path = List.of(new Foot(8,56,77), new Foot(7,56,77), START, CORNER, new Foot(6,56,79));
        var visited = new HashSet<Foot>();
        for (int i = 0; i < 4; i++) {
            Foot here = path.get(i);
            assertEquals(path.get(i + 1), SameCover.exit(here, enemy, visited, DRY, DRY, WALL));
            visited.add(here);
        }
        assertNull(SameCover.exit(path.get(4), enemy, visited, DRY, DRY, WALL));
        Vec3 corner = new Vec3(6.5, 56, 78.5);
        assertFalse(SameCover.opposite(corner, enemy, WALL));
        assertTrue(SameCover.turningCorner(corner, enemy, WALL));
        assertFalse(SameCover.turningCorner(new Vec3(6.5, 56, 79.5), enemy, WALL));
    }

    private static TeamSnapshot team(boolean wall, boolean clear, String sector, int rounds) {
        var band = new EngagementBand(12, 30);
        var gun = new Gun(band, 29, 30, true, false, false, false);
        var members = new ArrayList<Member>();
        var c = new Contact("blue", RED.distanceTo(BLUE), clear, false, true, false, 0, wall);
        members.add(new Member("red", Role.ASSAULTER, 1, gun, c, false, 0,
                Map.of(Route.FLANK, new Destination(CORNER, 1.85, 12, false),
                        Route.REAR, new Destination(new Foot(6, 56, 76), 4, 12, false))));
        for (String id : List.of("captain", "support", "guard")) {
            var source = new Gun(band, rounds, 30, true, false, false, false);
            members.add(new Member(id, id.equals("captain") ? Role.CAPTAIN : Role.RIFLEMAN, 1, source,
                    new Contact(sector, 8, false, true, false, false, 0), false, 0, Map.of()));
        }
        return new TeamSnapshot(20, true, Posture.FREE, false, members, new Window(false, -1,-1,-1,false),
                Optional.empty(), Feint.DISABLED);
    }

    @Test void commanderUsesRealDistanceAndOriginalPlannerOnlyWithWallProof() {
        assertTrue(decide("captain", "captain", team(false, false, "blue", 30)).isEmpty());
        var snapshot = team(true, false, "blue", 30);
        assertTrue(snapshot.members().stream().anyMatch(m -> m.closeConflict() && m.contact().distance() > 3));
        var plan = decide("captain", "captain", snapshot);
        assertEquals(FLANK, plan.get("red").duty());
        assertEquals(CORNER, plan.get("red").destination().orElseThrow().feet());
        assertEquals(SUPPRESS, plan.get("support").duty());
        assertEquals(CLOSE_FIRE, decide("captain", "captain", team(true, true, "blue", 30)).get("red").duty());
    }

    @Test void otherSectorOrLowAmmoCannotAuthorizeFlank() {
        assertEquals(EVACUATE, decide("captain", "captain", team(true, false, "other", 30)).get("red").duty());
        assertEquals(EVACUATE, decide("captain", "captain", team(true, false, "blue", 5)).get("red").duty());
    }

    @Test void assignmentIsNotAShotAndExpiredOrForeignReceiptsFailClosed() {
        var plan = decide("captain", "captain", team(true, false, "blue", 30));
        var mover = plan.get("red");
        var ally = plan.get("support");
        assertFalse(recentSupport(ally, mover, null, 24));
        assertFalse(recentSupport(ally, mover, 20L, 24));
        assertFalse(recentSupport(ally, mover, 25L, 24));
        assertFalse(recentSupport(mover, mover, 24L, 24));
        assertFalse(recentSupport(decide("captain", "captain", team(true, false, "other", 30)).get("support"), mover, 24L, 24));
        assertTrue(recentSupport(ally, mover, 21L, 24));
    }
}
