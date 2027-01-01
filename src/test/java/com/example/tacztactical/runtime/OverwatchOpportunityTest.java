package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.STATIONARY;
import static org.junit.jupiter.api.Assertions.*;

class OverwatchOpportunityTest {
    private final UUID a = new UUID(0, 1), b = new UUID(0, 2), gun = new UUID(0, 3);
    private final OverwatchOpportunity watch = new OverwatchOpportunity();

    private Assignment order(TeamPhasePlan.Duty duty, int rounds) {
        return new Assignment(duty, STATIONARY, Optional.empty(), "focus", rounds);
    }

    private TeamPhasePlan hold(long issued, int lease, Assignment second) {
        return new TeamPhasePlan(HOLD_FIRE, issued, lease, 1, Map.of(gun.toString(), order(SUPPRESS, 6),
                a.toString(), order(OVERWATCH, 0), b.toString(), second));
    }

    @Test void onlySpareStationaryRiflesMayLookAfterFormalReview() {
        var plan = hold(100, 48, order(AIMED_FIRE, 1));
        assertTrue(watch.available(plan, a, Role.RIFLEMAN, 106));
        assertFalse(watch.available(plan, a, Role.RIFLEMAN, 105));
        assertFalse(watch.available(plan, a, Role.RIFLEMAN, 148));
        assertFalse(watch.available(plan, a, Role.CAPTAIN, 106));
        assertFalse(watch.available(plan, gun, Role.RIFLEMAN, 106));
        assertFalse(watch.available(plan, b, Role.RIFLEMAN, 106));
        assertFalse(watch.available(hold(100, 48, order(RELOAD, 0)), a, Role.RIFLEMAN, 106));
        assertFalse(watch.available(hold(100, 48, order(OVERWATCH, 1)), b, Role.RIFLEMAN, 106));
        var moving = new TeamPhasePlan(LIMITED_ADVANCE, 100, 48, 1, plan.assignments());
        assertFalse(watch.available(moving, a, Role.RIFLEMAN, 106));
    }

    @Test void oneShooterAndThreeRealRoundsEvenWhenTheHoldIsReissued() {
        var plan = hold(100, 48, order(OVERWATCH, 0));
        assertTrue(watch.available(plan, b, Role.RIFLEMAN, 110));
        assertTrue(watch.claim(plan, a));
        assertFalse(watch.available(plan, b, Role.RIFLEMAN, 110));
        watch.fired(false);
        var reissue = hold(115, 33, order(OVERWATCH, 0));
        assertFalse(watch.claim(reissue, b));
        assertFalse(watch.available(reissue, b, Role.RIFLEMAN, 121));
        watch.fired(false);
        assertTrue(watch.available(reissue, a, Role.RIFLEMAN, 122));
        watch.fired(false);
        assertFalse(watch.available(reissue, a, Role.RIFLEMAN, 124));
        var next = hold(148, 48, order(OVERWATCH, 0));
        assertTrue(watch.available(next, b, Role.RIFLEMAN, 154));
        assertTrue(watch.claim(next, b));
        watch.fired(true);
        assertFalse(watch.available(next, b, Role.RIFLEMAN, 155));
    }

    private ThreatPriority.Contact sight(UUID id, double d, long tick, long previous, boolean clear) {
        return new ThreatPriority.Contact(id, new ThreatPriority.Sample(d, tick),
                previous < 0 ? null : new ThreatPriority.Sample(d, previous), clear);
    }

    @Test void needsCurrentClearInRangeBodyAndFreshConfirmationNotJustAnOldReport() {
        var valid = sight(a, 42, 110, 102, true);
        assertEquals(a, OverwatchOpportunity.choose(110, 42, null, List.of(valid)));
        for (var c : List.of(sight(a, 42.01, 110, 102, true), sight(a, 38, 109, 102, true),
                sight(a, 38, 110, 97, true), sight(a, 6, 110, -1, true), sight(a, 38, 110, 109, true),
                sight(a, 38, 110, 102, false), sight(a, Double.NaN, 110, 102, true)))
            assertNull(OverwatchOpportunity.choose(110, 42, null, List.of(c)));
    }

    @Test void retainRealContactOverCloserCandidateButNeverTrackThroughAnAlly() {
        var closer = sight(b, 21, 110, 102, true);
        var real = sight(a, 39, 110, 102, true);
        assertEquals(b, OverwatchOpportunity.choose(110, 42, null, List.of(real, closer)));
        assertEquals(a, OverwatchOpportunity.choose(110, 42, a, List.of(closer, real)));
        assertNull(OverwatchOpportunity.choose(110, 42, a, List.of(sight(a, 39, 110, 102, false))));
    }

    @Test void doesNotDipIntoAreaOrLowAmmoReserve() {
        assertFalse(OverwatchOpportunity.spare(0, 30));
        assertFalse(OverwatchOpportunity.spare(6, 12));
        assertFalse(OverwatchOpportunity.spare(10, 30));
        assertTrue(OverwatchOpportunity.spare(11, 30));
        assertFalse(OverwatchOpportunity.spare(11, 31));
        assertFalse(OverwatchOpportunity.spare(11, 0));
    }

    @Test void formalFloorAndPhysicalGatesRemainInFrontOfPrivateWatch() throws Exception {
        var plan = hold(100, 48, order(CLOSE_FIRE, 0));
        assertFalse(watch.available(plan, a, Role.RIFLEMAN, 110));
        String director = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/example/tacztactical/runtime/TeamPhaseDirector.java"));
        int privateGate = director.indexOf("private boolean spareWatch(");
        int defend = director.indexOf("private boolean defend(", privateGate);
        int execute = director.indexOf("boolean execute(ServerLevel", defend);
        assertTrue(privateGate >= 0 && defend > privateGate && execute > defend);
        String gate = director.substring(privateGate, defend);
        for (String required : new String[]{"currentPlan(e)", "still(m, p)", "covered(level, e, null, now)",
                "FireControl.range(m.role, e.environment)"}) assertTrue(gate.contains(required), required);
        String fire = director.substring(defend, execute);
        for (String required : new String[]{"operable(m, g)", "g.loadedRounds() <= 0", "ready(m, p, g, now)",
                "direct(level, e, m, p)", "FireControl.firePersonal("}) assertTrue(fire.contains(required), required);
        assertFalse(fire.contains("recordShot("));
    }
}
