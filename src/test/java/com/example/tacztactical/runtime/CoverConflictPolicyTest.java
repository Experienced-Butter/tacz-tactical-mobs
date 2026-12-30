package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.runtime.CoverConflictDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class CoverConflictPolicyTest {
    private final UUID team = UUID.randomUUID(), rival = UUID.randomUUID();
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();
    private final CoverOccupancy registry = new CoverOccupancy();
    private final Foot hide = new Foot(4, 64, 8);

    @Test void differentFacesAndInTransitRivalsCannotClaimTheSameSpace() {
        assertTrue(registry.claim(team, a, "tree:e", hide, 10));
        assertFalse(registry.claim(team, b, "tree:w", hide, 10));
        assertFalse(registry.claim(team, b, "tree:e", new Foot(12, 64, 8), 10));
        assertTrue(registry.free(team, b, "other", new Foot(5, 64, 8), 10));
        assertFalse(registry.claim(rival, b, "other", new Foot(6, 65, 8), 10));
        assertTrue(registry.free(rival, b, "other", new Foot(6, 66, 8), 10));
        assertTrue(registry.free(rival, b, "other", new Foot(6, 64, 9), 10));
    }

    @Test void replacementIsAtomicAndOldPeekCannotReleaseNewExit() {
        var next = new Foot(20, 64, 8);
        assertTrue(registry.claim(team, a, "tree", hide, 0));
        assertTrue(registry.claim(team, b, "rock", next, 0));
        assertFalse(registry.claim(team, a, null, next, 4));
        assertTrue(registry.owns(team, a, hide, false, 4));
        assertNotNull(registry.release(b, false));
        assertTrue(registry.claim(team, a, null, next, 5));
        assertNull(registry.release(a, false));
        assertFalse(registry.claim(team, b, null, next, 6));
        assertTrue(registry.free(team, b, "tree", hide, 6));
        registry.retire(team);
        assertTrue(registry.free(rival, b, null, next, 6));
    }

    @Test void ttlIsHalfOpenAndRefreshDoesNotDuplicateOwners() {
        registry.claim(team, a, "id", hide, 10);
        registry.claim(team, a, "id", hide, 18);
        assertTrue(registry.expire(17 + CoverOccupancy.TTL).isEmpty());
        assertEquals(1, registry.expire(18 + CoverOccupancy.TTL).size());
        assertTrue(registry.claim(rival, b, null, hide, 18 + CoverOccupancy.TTL));
        registry.remove(b);
        assertTrue(registry.free(team, a, null, hide, 18 + CoverOccupancy.TTL));
    }

    @Test void shortDistanceAloneIsNotPhysicalCoverEvidence() {
        assertTrue(shared(0, 0, true, false));
        assertTrue(shared(4, 1, false, true));
        assertFalse(shared(1, 0, false, false));
        assertFalse(shared(4.01, 0, false, true));
        assertFalse(shared(1, 1.01, true, true));
        assertFalse(shared(Double.NaN, 0, false, true));
    }

    private Member member(String id, double hp, int ammo, boolean close, boolean clear, String sector, int x) {
        var g = new Gun(new EngagementBand(12, 30), Math.max(0, ammo), 30, true, ammo < 0, false, false);
        var c = new Contact(sector, close ? 2 : 8, close && clear, !close && clear, close, false, 10);
        var d = new Destination(new Foot(x, 64, 3), 3, 10, false);
        return new Member(id, id.equals("captain") ? Role.CAPTAIN : Role.RIFLEMAN, hp, g, c, false, 0,
                x < 0 ? Map.of() : Map.of(Route.FLANK, d, Route.REAR, d));
    }

    private Member support() { return member("captain", 1, 6, false, true, "near", -1); }
    private Member close(String id, int x) { return member(id, 1, 10, true, false, "near", x); }
    private TeamSnapshot snapshot(Posture posture, Member... members) {
        return new TeamSnapshot(10, true, posture, true, List.of(members), new Window(false,-1,-1,-1,false),
                Optional.empty(), Feint.DISABLED);
    }
    private Map<String, Assignment> plan(Member... members) {
        return decide("captain", "captain", snapshot(Posture.FREE, members));
    }

    @Test void onlyRosterCaptainMayIssueAndWithdrawalIsNeverOverridden() {
        var s = snapshot(Posture.FREE, support(), close("a", 1), close("b", 2));
        assertTrue(decide("a", "captain", s).isEmpty());
        assertTrue(decide("a", "a", s).isEmpty());
        assertTrue(decide(null, null, s).isEmpty());
        assertTrue(decide("captain", "captain", snapshot(Posture.WITHDRAWING, support(), close("a", 1), close("b", 2))).isEmpty());
        assertTrue(plan(support(), member("a", 1, 10, false, true, "near", -1)).isEmpty());
    }

    @Test void closeFireBeatsHesitationAndIneligibleMembersEvacuate() {
        var result = plan(support(), member("fit", .31, 1, true, true, "near", 1),
                member("critical", .30, 10, true, true, "near", 2), member("empty", 1, 0, true, true, "near", 3),
                member("warning", 1, -1, true, true, "near", 4), close("trapped", -1));
        assertEquals(CLOSE_FIRE, result.get("fit").duty());
        assertEquals(SUPPRESS, result.get("captain").duty());
        for (var id : List.of("critical", "empty", "warning", "trapped")) assertEquals(EVACUATE, result.get(id).duty());
        assertTrue(result.get("trapped").destination().isEmpty());
    }

    @Test void flankRequiresSameSectorSupportQuotaAndUniqueExit() {
        var result = plan(support(), close("a", 1), close("b", 1), close("c", 2), close("d", 3),
                close("e", 4), close("f", 5), member("g", 1, 10, true, false, "other", 6));
        assertEquals(2, result.values().stream().filter(a -> a.duty() == FLANK).count());
        assertEquals(FLANK, result.get("a").duty());
        assertEquals(EVACUATE, result.get("b").duty());
        assertTrue(result.get("b").destination().isEmpty());
        var exits = result.values().stream().flatMap(a -> a.destination().stream()).map(Destination::feet).toList();
        assertEquals(exits.size(), new HashSet<>(exits).size());
        var other = plan(support(), close("z", 4), member("a", 1, 10, true, false, "other", 6));
        assertEquals(EVACUATE, other.get("a").duty());
        assertEquals(FLANK, other.get("z").duty());
        var defense = decide("captain", "captain", snapshot(Posture.DEFENSIVE, support(), close("a", 1), close("b", 2)));
        assertTrue(defense.values().stream().noneMatch(a -> a.duty() == FLANK));
    }

    @Test void noActiveFireRecoversWithoutInventingSupportOrDuplicateDestinations() {
        var result = plan(member("captain", 1, 5, false, true, "near", -1), close("a", 1), close("b", 1));
        assertEquals(OVERWATCH, result.get("captain").duty());
        assertEquals(EVACUATE, result.get("a").duty());
        assertEquals(EVACUATE, result.get("b").duty());
        assertEquals(1, result.values().stream().filter(a -> a.destination().isPresent()).count());
        assertTrue(result.values().stream().noneMatch(Assignment::activeFire));
    }
}
