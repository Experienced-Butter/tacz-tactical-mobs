package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlanner;
import com.example.tacztactical.core.team.TeamReadinessPolicy;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlanner.Status.*;
import static com.example.tacztactical.runtime.P0Diagnostics.Lane.*;
import static com.example.tacztactical.runtime.TeamPhaseDirector.*;
import static org.junit.jupiter.api.Assertions.*;

/** Production decision, readiness and review clocks over one roster. No mock projectile is credited. */
class P0SuccessionRuntimeTest {
    private static final UUID C = id(1), G = id(2), R = id(3), TARGET = id(99);
    private static final Point REPORT = new Point(0, 65, 40);
    private static final Set<UUID> LINKED = Set.of(C, G, R, id(4), id(5), id(6), id(7));
    private static UUID id(int n) { return new UUID(0, n); }

    private static Member gun(UUID id, int rounds, boolean ready, boolean direct, boolean area, boolean hard) {
        var gun = new Gun(new EngagementBand(20, 30), rounds, 30, ready, false, false, rounds < 30);
        var contact = new Contact(TARGET.toString(), 40, direct, area, false, false, 0);
        return new Member(id.toString(), id.equals(C) ? Role.CAPTAIN : Role.RIFLEMAN, 1, gun, contact, hard, 0, Map.of());
    }

    private static List<Member> roster(Member primary, Member reserve) {
        var team = new ArrayList<Member>();
        for (int n = 1; n <= 7; n++) team.add(n == 2 ? primary : n == 3 ? reserve
                : gun(id(n), 30, true, false, false, n == 4));
        return team;
    }

    private static Decision decideAt(long now, List<Member> team) {
        return decision(C.toString(), now, Posture.FREE, false, team, true);
    }

    private static Map<UUID, String> candidates(List<Member> team) {
        var result = new HashMap<UUID, String>();
        for (var m : team) if (TeamReadinessPolicy.candidate(m, true, true, m.gun().ready() ? 0 : 100, 0, 0))
            result.put(UUID.fromString(m.id()), "rifle");
        return result;
    }

    @Test void loggedLoneAreaLaneDoesNotCreateAReserveOrLoseItsFloor() {
        for (int rounds : new int[]{0, 1, 5, 6, 30}) {
            var team = roster(gun(G, rounds, rounds > 0, false, true, false), gun(R, 30, true, false, false, true));
            var result = decideAt(100, team);
            var policy = new TeamReadinessPolicy();
            assertFalse(policy.grant(result.status(), C, TARGET, LINKED, candidates(team), REPORT, 99, 100));
            assertFalse(policy.grantUnderstudy(result.plan().orElse(null), C, TARGET, LINKED, candidates(team), REPORT, 99, 100));
            if (rounds < 6) {
                assertEquals(NO_ACTIVE_FIRE, result.status());
                assertTrue(candidates(team).isEmpty());
            } else {
                var hold = result.plan().orElseThrow();
                assertEquals(SUPPRESS, hold.assignments().get(G.toString()).duty());
                assertSame(hold, new HoldReview().rotate(hold, 103, G.toString(), 6, 30, true, true));
            }
        }
    }

    @Test void singleGunContinuesWhileColdReservePreparesThenEarnsDirectAssignment() {
        var team = roster(gun(G, 8, true, false, true, false), gun(R, 30, false, true, true, true));
        var result = decideAt(100, team);
        var hold = result.plan().orElseThrow();
        var policy = new TeamReadinessPolicy();
        assertFalse(policy.grant(result.status(), C, TARGET, LINKED, candidates(team), REPORT, 99, 100));
        assertTrue(policy.grantUnderstudy(hold, C, TARGET, LINKED, candidates(team), REPORT, 99, 100));
        assertEquals(Set.of(R), policy.order().guns().keySet());
        assertFalse(policy.order().valid(C, TARGET, 108));
        assertFalse(policy.order().valid(C, id(98), 103));
        assertEquals(OVERWATCH, hold.assignments().get(R.toString()).duty());
        assertEquals(SUPPRESS, hold.assignments().get(G.toString()).duty());
        var review = new HoldReview();
        var warm = roster(team.get(1), gun(R, 30, true, true, true, true));
        var direct = new HashSet<String>();
        for (var m : warm) if (m.gun().live() && m.contact().aimedLane()) direct.add(m.id());
        assertSame(hold, review.check(hold, 103, direct));
        var relieved = review.check(hold, 106, direct);
        assertEquals(AIMED_FIRE, relieved.assignments().get(R.toString()).duty());
        assertEquals(SUPPRESS, relieved.assignments().get(G.toString()).duty());
        assertEquals(148, relieved.issuedAt() + relieved.leaseTicks());
        assertFalse(floorReady(false, true, true, relieved.issuedAt(), null, 106));
        assertFalse(floorReady(true, true, false, relieved.issuedAt(), 105L, 106));
        policy.finish(106, true);
        assertNull(policy.order());
    }

    @Test void coldOnlyGunStillUsesExclusivePreparationAndRechecksActualStatus() {
        var cold = roster(gun(G, 30, false, false, true, false), gun(R, 30, true, false, false, false));
        var refused = decideAt(100, cold);
        assertEquals(NO_ACTIVE_FIRE, refused.status());
        var policy = new TeamReadinessPolicy();
        assertTrue(policy.grant(refused.status(), C, TARGET, LINKED, candidates(cold), REPORT, 99, 100));
        assertEquals(Set.of(G), policy.order().guns().keySet());
        var ready = decideAt(102, roster(gun(G, 30, true, false, true, false), cold.get(2)));
        assertEquals(PLANNED, ready.status());
        policy.finish(102, ready.plan().isPresent());
        assertNull(policy.order());
        assertEquals(HOLD_FIRE, ready.plan().orElseThrow().phase());
    }

    @Test void reliefLegRequiresBudgetAndActualFireThenArrivalIsAWholeNewSample() {
        var watch = gun(R, 30, true, false, false, false);
        var leg = new Destination(new Foot(2, 64, 0), 38, 22, true, true);
        var mover = new Member(watch.id(), watch.role(), 1, watch.gun(), watch.contact(), false, 0, Map.of(Route.FORWARD, leg));
        int budget = TeamPhasePlanner.supportBudget(30, leg.etaTicks());
        assertEquals(17, budget);
        assertTrue(TeamPhasePlanner.supportBudget(75, 22) > budget);
        assertEquals(HOLD_FIRE, decideAt(100, roster(gun(G, budget - 1, true, false, true, false), mover))
                .plan().orElseThrow().phase());
        var plan = decideAt(100, roster(gun(G, budget, true, false, true, false), mover)).plan().orElseThrow();
        assertEquals(LIMITED_ADVANCE, plan.phase());
        var move = plan.assignments().get(watch.id());
        var support = plan.assignments().get(G.toString());
        assertTrue(move.destination().orElseThrow().reliefWindow());
        assertEquals(TeamPhasePlan.Profile.SPRINT_BOUND, move.profile());
        assertFalse(move.activeFire());
        assertFalse(supports(support, move, 100, null, 101, true));
        assertTrue(supports(support, move, 100, 100L, 101, true));
        assertFalse(supports(support, move, 100, 100L, 109, true));
        var arrived = decideAt(122, roster(gun(G, 10, true, false, true, false), gun(R, 30, true, false, false, true)))
                .plan().orElseThrow();
        assertEquals(OVERWATCH, arrived.assignments().get(watch.id()).duty());
        assertTrue(TeamExposureDirector.eligible(arrived, gun(R, 30, true, false, false, true)));
        var review = new HoldReview();
        assertSame(arrived, review.check(arrived, 125, Set.of(), Set.of(watch.id())));
        assertSame(arrived, review.check(arrived, 128, Set.of(), Set.of()));
        assertSame(arrived, review.check(arrived, 131, Set.of(), Set.of(watch.id())));
        assertEquals(SUPPRESS, review.check(arrived, 134, Set.of(), Set.of(watch.id())).assignments().get(watch.id()).duty());
    }

    @Test void actualHandoverNeverMeansOpenGroundReloadOrReusingOldShots() {
        var hold = decideAt(100, roster(gun(G, 12, true, false, true, true), gun(R, 30, true, true, true, false)))
                .plan().orElseThrow();
        var review = new HoldReview();
        assertSame(hold, review.rotate(hold, 103, G.toString(), 9, 30, true, false));
        var uncovered = new HoldReview().rotate(hold, 103, G.toString(), 9, 30, false, true);
        assertEquals(OVERWATCH, uncovered.assignments().get(G.toString()).duty());
        var rotated = review.rotate(hold, 103, G.toString(), 9, 30, true, true);
        var reload = rotated.assignments().get(G.toString());
        assertEquals(RELOAD, reload.duty());
        assertEquals(AIMED_FIRE, rotated.assignments().get(R.toString()).duty());
        assertFalse(reloadAllowed(reload, false, false, true, false, floorReady(true, true, false, 103, 102L, 103)));
        assertFalse(reloadAllowed(reload, false, false, false, false, true));
        assertTrue(reloadAllowed(reload, false, false, true, false, floorReady(true, true, false, 103, 104L, 104)));
        assertEquals(148, rotated.issuedAt() + rotated.leaseTicks());
    }

    @Test void upperTorsoMustIndependentlyPassAndCanRestoreOneRoundAimedFire() {
        var box = new AABB(-.3, 0, 39.7, .3, 2, 40.3);
        var eye = new Vec3(0, 1.6, 0);
        var samples = new ArrayList<P0Diagnostics.Lane>();
        var point = FireControl.selectVisiblePoint(eye, box, 42, true, p -> p.y > 1 ? PASS : BLOCK, samples::add);
        assertEquals(List.of(BLOCK, PASS), samples);
        assertTrue(box.contains(point));
        assertEquals(1.44, point.y, .00001);
        var team = roster(gun(G, 1, true, point != null, true, false), gun(R, 30, true, false, false, true));
        assertEquals(AIMED_FIRE, decideAt(100, team).plan().orElseThrow().assignments().get(G.toString()).duty());
        for (var denial : List.of(ALLY, UNLOADED, BLOCK)) {
            samples.clear();
            assertNull(FireControl.selectVisiblePoint(eye, box, 42, true, p -> denial, samples::add));
            assertEquals(denial == BLOCK ? 2 : 1, samples.size());
        }
        assertNull(FireControl.selectVisiblePoint(eye, box, 42, false, p -> p.y > 1 ? PASS : BLOCK, null));
        assertNull(FireControl.selectVisiblePoint(eye, box, 39, true, p -> fail("range before ray"), null));
    }
}
