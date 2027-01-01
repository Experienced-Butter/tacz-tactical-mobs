package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.function.Predicate;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.runtime.CoverConflictDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class LateCoverStallTest {
    private static final Vec3 PISTOL = new Vec3(8.60, 56, 76.59), SHOTGUN = new Vec3(9.88, 56, 77.11);
    private static final Vec3 BLUE = new Vec3(8.44, 56, 80.53), WOUNDED = new Vec3(7.25, 56, 79.97);
    private static final HardCell WALL = (x,y,z) -> x >= 7 && x <= 9 && z == 78 && (y == 56 || y == 57);
    private static final Predicate<Foot> DRY = f -> !WALL.hard(f.x(), f.y(), f.z());
    private static final EngagementBand BAND = new EngagementBand(12, 30);

    @Test void r72AllFourPairsRequireAnInterveningWallInBothDirections() {
        for (var red : List.of(PISTOL, SHOTGUN)) for (var blue : List.of(BLUE, WOUNDED)) {
            double d = red.distanceTo(blue);
            assertTrue(d > 3.5 && d < 4);
            assertTrue(SameCover.opposite(red, blue, WALL));
            assertTrue(SameCover.opposite(blue, red, WALL));
            assertFalse(SameCover.opposite(red, blue, (x,y,z) -> false));
            assertFalse(SameCover.opposite(red, blue, (x,y,z) -> x == 6 && z == 78));
            assertFalse(shared(d*d, 0, true, true));
            assertNull(evidence(d*d, 0, true, true, true));
            assertEquals("separated", pairEnd(true, d*d, 0)); // diagnostic for old two-block contacts only
        }
        assertEquals("evidence_lost", pairEnd(true, 4, 1));
        assertTrue(shared(4, 1, false, true));
    }

    @Test void rotationAndNearFacesMatterEvenInsideTheBroadPhase() {
        assertTrue(SameCover.opposite(new Vec3(PISTOL.z,56,PISTOL.x), new Vec3(BLUE.z,56,BLUE.x),
                (x,y,z) -> WALL.hard(z,y,x)));
        assertFalse(SameCover.opposite(PISTOL, new Vec3(8.6,56,81), WALL));
        assertFalse(SameCover.opposite(PISTOL, BLUE.add(0,1.01,0), WALL));
        assertFalse(SameCover.opposite(PISTOL, new Vec3(9,56,77.7), WALL));
        assertFalse(SameCover.opposite(PISTOL, BLUE.add(0,0,8), (x,y,z) -> fail("far scan")));
    }

    @Test void recessedStartCanRoundTheWallWithFreshCardinalChecks() {
        Foot from = new Foot(8,56,76);
        var visited = new HashSet<Foot>();
        while (SameCover.turningCorner(new Vec3(from.x()+.5,56,from.z()+.5), BLUE, WALL)) {
            var next = SameCover.exit(from, BLUE, visited, DRY, DRY, WALL);
            assertNotNull(next);
            assertTrue(visited.add(from));
            assertTrue(visited.size() <= 5);
            assertEquals(1, Math.abs(next.x()-from.x()) + Math.abs(next.z()-from.z()));
            assertTrue(DRY.test(next));
            from = next;
        }
        assertFalse(visited.isEmpty());
        assertFalse(SameCover.opposite(new Vec3(from.x()+.5,56,from.z()+.5), BLUE, WALL));
    }

    @Test void noLegalFirstStepOrUnbrokenScreenGivesNoExit() {
        var start = new Foot(8,56,76);
        assertNull(SameCover.exit(start, BLUE, Set.of(), f -> false, DRY, WALL));
        assertNull(SameCover.exit(start, BLUE, Set.of(), f -> f.z() < 78, f -> f.z() < 78, (x,y,z) -> z == 78));
    }

    private static Map<String,Assignment> plan(String sector, int rounds, boolean reload, boolean lane, double health) {
        var members = new ArrayList<Member>();
        var gun = new Gun(BAND,17,17,true,false,false,false);
        var wall = new Contact("blue", PISTOL.distanceTo(BLUE),false,false,true,false,0,true);
        members.add(new Member("red",Role.ASSAULTER,1,gun,wall,false,0,
                Map.of(Route.FLANK,new Destination(new Foot(8,56,77),3.03,12,false))));
        for (String id : List.of("captain","support","guard")) {
            members.add(new Member(id,id.equals("captain") ? Role.CAPTAIN : Role.RIFLEMAN,health,
                    new Gun(BAND,rounds,30,true,false,reload,false),
                    new Contact(sector,20,false,lane,false,false,0),false,0,Map.of()));
        }
        return decide("captain","captain",new TeamSnapshot(20,true,Posture.FREE,false,members,
                new Window(false,-1,-1,-1,false),Optional.empty(),Feint.DISABLED));
    }

    @Test void aRealLaneCanWaitThroughAdsButMovementStillNeedsAFreshShot() {
        var draft = plan("blue",30,false,true,1);
        assertTrue(coordinatedWall(draft));
        var mover = draft.get("red");
        var supporter = draft.get("support");
        assertEquals(FLANK,mover.duty());
        assertEquals(SUPPRESS,supporter.duty());
        for (int tick = 0; tick <= 18; tick++) {
            assertTrue(SameCover.opposite(new Vec3(8.44,56,77.09 - Math.min(tick,3)*.08),BLUE,WALL));
            assertFalse(supportTimedOut(true,tick));
            assertFalse(recentSupport(supporter,mover,null,20+tick));
        }
        assertTrue(recentSupport(supporter,mover,38L,41));
        assertFalse(recentSupport(supporter,mover,38L,42));
        assertTrue(supportTimedOut(true,24));
        assertTrue(supportTimedOut(false,3));
    }

    @Test void unavailableSupportHandsOffOriginalShortGunInsteadOfPublishingRecovery() {
        for (var draft : List.of(plan("other",30,false,true,1),plan("blue",30,false,false,1),
                plan("blue",0,false,true,1),plan("blue",30,true,true,1),plan("blue",30,false,true,.01))) {
            assertFalse(coordinatedWall(draft));
            assertTrue(WallSortie.personal(Role.ASSAULTER,true,false,false,!coordinatedWall(draft)));
        }
        assertFalse(WallSortie.personal(Role.ASSAULTER,true,false,false,false));
    }

    @Test void outOfCommandIsNotAnOverrideForHealthReloadWithdrawalOrDefence() {
        assertTrue(WallSortie.personal(Role.SHOTGUNNER,false,false,false,false));
        assertFalse(WallSortie.personal(Role.SHOTGUNNER,false,true,false,true));
        assertFalse(WallSortie.personal(Role.SHOTGUNNER,true,false,true,true));
        assertFalse(WallSortie.personal(Role.RIFLEMAN,false,false,false,true));
        assertFalse(WallSortie.ready(Role.SHOTGUNNER,false,6,false,false));
        assertFalse(WallSortie.ready(Role.SHOTGUNNER,true,0,false,false));
        assertFalse(WallSortie.ready(Role.SHOTGUNNER,true,6,true,false));
        assertFalse(WallSortie.ready(Role.SHOTGUNNER,true,6,false,true));
    }
}
