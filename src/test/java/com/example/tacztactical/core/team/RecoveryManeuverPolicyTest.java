package com.example.tacztactical.core.team;

import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlanner.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryManeuverPolicyTest {
    private static final UUID CAP = new UUID(1, 1), SHOOTER = new UUID(1, 2), TARGET = new UUID(2, 1);
    private static final Set<UUID> TEAM = Set.of(CAP, SHOOTER);
    private static final Foot HIDE = new Foot(4, 64, 0);
    private static final Destination DEST = new Destination(HIDE, 30, 42, true, true);
    private static final Gate OPEN = gate(NO_ACTIVE_FIRE, CAP, TEAM, 0);
    private final RecoveryManeuverPolicy policy = new RecoveryManeuverPolicy();

    private static Gate gate(TeamPhasePlanner.Status status, UUID cap, Set<UUID> members, int block) {
        return new Gate(status, cap, TARGET, members, block == 1, block == 2, block == 3,
                block == 4, block == 5, block == 6);
    }

    private static Member member(UUID id, boolean hard, boolean hit, double stress, boolean direct, boolean area) {
        var gun = new Gun(new EngagementBand(12, 12), 30, 30, true, false, false, false);
        var contact = new Contact(TARGET.toString(), direct ? 30 : 34, direct, area, false, hit, stress);
        return new Member(id.toString(), id.equals(CAP) ? Role.CAPTAIN : Role.RIFLEMAN, 1, gun, contact, hard, 0, Map.of());
    }

    private static Member mover() { return member(SHOOTER, true, false, 0, false, false); }
    private boolean grant(long tick) { return policy.grant(OPEN, mover(), Origin.SAFE, false, DEST, 0, tick); }

    @Test void onlyExplicitSilenceWithARealCommanderAndNoCompetingOwner() {
        for (var status : TeamPhasePlanner.Status.values())
            assertEquals(status == NO_ACTIVE_FIRE, gate(status, CAP, TEAM, 0).open());
        assertFalse(gate(null, CAP, TEAM, 0).open());
        assertFalse(gate(NO_ACTIVE_FIRE, null, TEAM, 0).open());
        assertFalse(gate(NO_ACTIVE_FIRE, TARGET, TEAM, 0).open());
        assertFalse(gate(NO_ACTIVE_FIRE, CAP, Set.of(CAP), 0).open());
        assertFalse(policy.eligible(gate(NO_ACTIVE_FIRE, SHOOTER, TEAM, 0), mover(), Origin.SAFE, false, 1));
        for (int block = 1; block <= 6; block++)
            assertFalse(policy.grant(gate(NO_ACTIVE_FIRE, CAP, TEAM, block), mover(), Origin.SAFE, false, DEST, 0, 1));
        assertNull(policy.active());
    }

    @Test void pressureInjuryGunServiceAndEitherExistingLaneBlockDeparture() {
        for (var sample : List.of(member(SHOOTER, true, true, 0, false, false),
                member(SHOOTER, true, false, MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD, false, false),
                member(SHOOTER, true, false, 0, true, false), member(SHOOTER, true, false, 0, false, true)))
            assertFalse(policy.eligible(OPEN, sample, Origin.SAFE, false, 1));
        assertFalse(policy.eligible(OPEN, mover(), Origin.SAFE, true, 1));
        var reloading = new Member(SHOOTER.toString(), Role.RIFLEMAN, 1,
                new Gun(new EngagementBand(12, 12), 0, 30, true, false, true, false), mover().contact(), true, 0, Map.of());
        assertFalse(policy.eligible(OPEN, reloading, Origin.SAFE, false, 1));
    }

    @Test void rejectsUnsafeEndpointsOverrunBacktrackingAndUnknownPaths() {
        assertFalse(policy.eligible(OPEN, mover(), Origin.EXPOSED, false, 0));
        assertFalse(policy.eligible(OPEN, member(SHOOTER, false, false, 0, false, false), Origin.SAFE, false, 0));
        assertFalse(policy.grant(OPEN, mover(), Origin.SAFE, false, null, 0, 0));
        for (var d : List.of(new Destination(HIDE, 30, 42, false), new Destination(HIDE, 30, 49, true),
                new Destination(HIDE, 11, 42, true), new Destination(HIDE, 33.5, 42, true), new Destination(HIDE, 35, 42, true)))
            assertFalse(policy.grant(OPEN, mover(), Origin.SAFE, false, d, 0, 0));
        for (var cost : new double[]{1.51, Double.NaN, Double.POSITIVE_INFINITY, -1})
            assertFalse(RecoveryManeuverPolicy.destination(mover(), Origin.SAFE, DEST, cost));
        assertTrue(RecoveryManeuverPolicy.destination(mover(), Origin.SAFE, DEST, 1.5));
        assertFalse(RecoveryManeuverPolicy.destination(mover(), Origin.SCREENED, DEST, .01));
    }

    @Test void screenRequiresNearbyHardVoxelsAgainstAllThreats() {
        record Wall(int at, boolean known) implements Field {
            public boolean hard(int x, int y, int z) { return x == at; }
            public boolean known(int x, int y, int z) { return known; }
            public boolean walkable(Foot f) { return true; }
        }
        var start = new Point(.5, 64, .5);
        var enemy = new Point(34.5, 65.62, .5);
        assertFalse(RecoveryManeuverPolicy.screened(new Wall(2, true), start, List.of()));
        assertFalse(RecoveryManeuverPolicy.screened(new Wall(2, false), start, List.of(enemy)));
        assertFalse(RecoveryManeuverPolicy.screened(new Wall(6, true), start, List.of(enemy)));
        assertFalse(RecoveryManeuverPolicy.screened(new Wall(2, true), start, List.of(enemy, new Point(-30, 65, .5))));
        assertTrue(RecoveryManeuverPolicy.screened(new Wall(2, true), start, List.of(enemy)));
        assertTrue(policy.grant(OPEN, member(SHOOTER, false, false, 0, false, false), Origin.SCREENED, false, DEST, 0, 1));
    }

    @Test void singleFixedLeaseRosterFocusAndAttemptBudget() {
        assertTrue(grant(10));
        var lease = policy.active();
        assertFalse(policy.grant(OPEN, member(CAP, true, false, 0, false, false), Origin.SAFE, false, DEST, 0, 11));
        assertFalse(grant(35));
        assertSame(lease, policy.active());
        assertTrue(lease.current(CAP, TARGET, TEAM, 51));
        assertFalse(lease.current(CAP, TARGET, TEAM, 52));
        assertFalse(lease.current(CAP, CAP, TEAM, 15));
        assertFalse(lease.current(SHOOTER, TARGET, TEAM, 15));
        assertFalse(lease.current(CAP, TARGET, Set.of(CAP), 15));
        assertEquals(Outcome.STOP, lease.check(52, true, true, true));
        assertEquals(Outcome.STOP, lease.check(15, false, false, true));
        policy.finish(52);
        assertFalse(grant(66));
        assertTrue(grant(67));
        policy.finish(70);
        assertFalse(grant(200));
        assertTrue(policy.grant(OPEN, member(CAP, true, false, 0, false, false), Origin.SAFE, false, DEST, 0, 200));
    }

    private static TeamPhasePlanner.Result plan(long now, Member shooter) {
        return TeamPhasePlanner.planDirectHold(new TeamSnapshot(now, true, Posture.DEFENSIVE, false,
                List.of(member(CAP, true, false, 0, false, false), shooter),
                new Window(true, -1, -1, -1, false), Optional.empty(), Feint.DISABLED));
    }

    @Test void outOfRangeToResampleNeedsIndependentNewLaneForAimedHold() {
        assertEquals(NO_ACTIVE_FIRE, plan(100, mover()).status());
        assertTrue(grant(100));
        var lease = policy.active();
        assertEquals(Outcome.RUN, lease.check(105, true, false, false));
        assertEquals(Outcome.STOP, lease.check(120, true, true, false));
        assertEquals(Outcome.RESAMPLE, lease.check(120, true, true, true));
        policy.finish(120);
        assertNull(policy.active());
        assertEquals(NO_ACTIVE_FIRE, plan(121, mover()).status());
        var hold = plan(122, member(SHOOTER, true, false, 0, true, false)).plan().orElseThrow();
        assertEquals(TeamPhasePlan.Phase.HOLD_FIRE, hold.phase());
        assertEquals(TeamPhasePlan.Duty.AIMED_FIRE, hold.assignments().get(SHOOTER.toString()).duty());
    }
}
