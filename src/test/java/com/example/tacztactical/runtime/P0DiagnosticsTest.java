package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlanner.Status;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.State;
import com.example.tacztactical.runtime.P0Diagnostics.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.example.tacztactical.runtime.P0Diagnostics.Lane.*;
import static org.junit.jupiter.api.Assertions.*;

class P0DiagnosticsTest {
    private static final Pose STILL = new Pose(true, false, true, true, 10, 10);
    private static final UUID FOCUS = new UUID(1, 1), CAPTAIN = new UUID(2, 2);

    private static State gun(int rounds) {
        return new State(null, rounds, 30, false, false, false, 0, 0, 0, false, false,
                true, false, rounds > 0, 0, 0, 0, 0);
    }

    private static Readiness sample(State g, boolean emptyHand, Lane direct, Lane area) {
        return new Readiness(g, emptyHand, g != null, false, false, false, true, 0, 0, STILL, direct, area);
    }

    @Test void missingUnknownEmptyAndLowRoundsHaveDistinctReasons() {
        assertEquals("NO_GUN|DIRECT_NOT_SAMPLED|AREA_NOT_SAMPLED", sample(null, true, NOT_SAMPLED, NOT_SAMPLED).reasons());
        assertEquals("NO_GUN_SAMPLE|DIRECT_NOT_SAMPLED|AREA_NOT_SAMPLED", sample(null, false, NOT_SAMPLED, NOT_SAMPLED).reasons());
        assertEquals("EMPTY|CANNOT_FIRE|DIRECT_NOT_SAMPLED|AREA_NOT_SAMPLED", sample(gun(0), false, NOT_SAMPLED, NOT_SAMPLED).reasons());
        for (int count : List.of(1, 5)) assertEquals("LOW_SUPPRESS_AMMO|DIRECT_BLOCK", sample(gun(count), false, BLOCK, PASS).reasons());
        assertEquals("NONE", sample(gun(6), false, PASS, PASS).reasons());
    }

    @Test void temporaryBlockersDoNotEraseIndependentLaneOrGunEvidence() {
        var g = new State(null, 10, 30, false, true, false, 30, 2, 5, false, true,
                false, false, false, 0, 0, 0, 0);
        var pose = new Pose(false, false, false, false, -1, 10);
        var read = new Readiness(g, false, true, true, false, true, false, 1, 3, pose, NOLOS, ALLY);
        assertEquals("RELOAD|BOLT|COOLDOWN|CANNOT_FIRE|NEED_AIM|NEED_POSE|UNSETTLED|DRAW|WARNING|HEALTH|SPRINT|NEXT_SHOT|RELOCATE|DIRECT_NOLOS|AREA_ALLY", read.reasons());
        assertFalse(pose.settled(g));
        assertEquals("DIRECT_OUTOFRANGE|AREA_UNLOADED", sample(gun(9), false, OUTOFRANGE, UNLOADED).reasons());
        assertEquals("DIRECT_NOT_SAMPLED|AREA_STALE", sample(gun(9), false, NOT_SAMPLED, STALE).reasons());
    }

    @Test void unknownTimesNeverProveSettling() {
        assertEquals(-1, P0Diagnostics.age(10, -1));
        assertEquals(-1, P0Diagnostics.age(10, 11));
        assertEquals(0, P0Diagnostics.age(10, 10));
        assertNull(STILL.settled(null));
        assertNull(new Pose(true, false, true, true, 10, -1).settled(gun(9)));
        assertFalse(new Pose(true, false, true, true, 9, 10).settled(gun(9)));
        assertTrue(STILL.settled(gun(9)));
    }

    @Test void tokenFormatSeparatesUnknownFromPassWithoutWhitespace() {
        var s = sample(gun(6), false, NOT_SAMPLED, BLOCK);
        assertEquals("tick=30 day=1 time=9 event=TEAM_MEMBER_READINESS plan=- direct=NOT_SAMPLED area=BLOCK reasons=DIRECT_NOT_SAMPLED|AREA_BLOCK",
                TacticalTrace.line(30, 24009, "TEAM_MEMBER_READINESS", null, null, "plan", null,
                        "direct", s.direct(), "area", s.area(), "reasons", s.reasons()));
    }

    @Test void identicalRefusalsAreBoundedButChangesSurface() {
        var stamp = new Stamp(100, FOCUS, CAPTAIN, "NO_ACTIVE_FIRE", "BLOCK");
        for (long now : List.of(105L, 110L, 115L, 119L))
            assertFalse(stamp.due(now, FOCUS, CAPTAIN, "NO_ACTIVE_FIRE", "BLOCK", false));
        assertTrue(stamp.due(120, FOCUS, CAPTAIN, "NO_ACTIVE_FIRE", "BLOCK", false));
        assertTrue(stamp.due(105, FOCUS, CAPTAIN, "NO_ACTIVE_FIRE", "ALLY", false));
        assertTrue(stamp.due(105, CAPTAIN, CAPTAIN, "NO_ACTIVE_FIRE", "BLOCK", false));
        assertFalse(stamp.due(101, FOCUS, null, "NO_COMMANDER", "", true));
        assertTrue(stamp.due(105, FOCUS, null, "NO_COMMANDER", "", true));
    }

    @Test void reportMetadataDoesNotRefreshOrPromoteAStaleObservation() {
        var cover = new CoverCoordinator();
        assertEquals(new Report("NONE", -1), cover.reportInfo(FOCUS, 10));
        cover.refreshReports(FOCUS, new Vec3(1, 1, 1), 10, 22);
        assertEquals(new Report("LAST_SEEN_FEET", 12), cover.reportInfo(FOCUS, 22));
        assertNotNull(cover.observed(FOCUS, 22, 12));
        assertEquals(new Report("LAST_SEEN_FEET", 13), cover.reportInfo(FOCUS, 23));
        assertNull(cover.observed(FOCUS, 23, 12));
        var eye = new Point(2, 2, 2);
        cover.remember(FOCUS, eye, 24);
        cover.refreshReports(FOCUS, Vec3.ZERO, 24, 25);
        assertEquals(new Report("TEAM_VISUAL_EYE", 1), cover.reportInfo(FOCUS, 25));
        assertEquals(eye, cover.observed(FOCUS, 25, 12));
        assertEquals(new Report("NONE", -1), cover.reportInfo(CAPTAIN, 25));
    }

    private static Member member(Role role, int rounds) {
        var gun = new Gun(new EngagementBand(20, 30), rounds, 30, true, false, false, false);
        return new Member(role.name(), role, 1, gun, new Contact("test", 20, false, true, false, false, 0),
                false, 0, Map.of());
    }

    @Test void plannerStatusSurvivesAndLegacyPlanStillAgrees() {
        var captain = member(Role.CAPTAIN, 5);
        var team = List.of(captain, member(Role.RIFLEMAN, 1));
        assertEquals(Status.NO_TEAM, TeamPhaseDirector.decision(captain.id(), 1, Posture.FREE, false, List.of(captain), true).status());
        assertEquals(Status.NO_COMMANDER, TeamPhaseDirector.decision(captain.id(), 1, Posture.INDEPENDENT, false, team, true).status());
        assertEquals(Status.WITHDRAWING, TeamPhaseDirector.decision(captain.id(), 1, Posture.WITHDRAWING, false, team, true).status());
        assertEquals(Status.NO_ACTIVE_FIRE, TeamPhaseDirector.decision(captain.id(), 1, Posture.FREE, false, team, true).status());
        assertEquals("NO_COMMANDER", TeamPhaseDirector.decision(null, 1, Posture.FREE, false, team, true).reason());
        assertEquals("NO_REPORT", TeamPhaseDirector.decision(captain.id(), 1, Posture.FREE, false, team, false).reason());
        var armed = List.of(captain, member(Role.RIFLEMAN, 6));
        var result = TeamPhaseDirector.decision(captain.id(), 1, Posture.FREE, false, armed, true);
        assertEquals(Status.PLANNED, result.status());
        assertEquals(1, result.plan().orElseThrow().minimumFire());
        assertEquals(result.plan(), TeamPhaseDirector.decide(captain.id(), 1, Posture.FREE, false, armed, true));
    }
}
