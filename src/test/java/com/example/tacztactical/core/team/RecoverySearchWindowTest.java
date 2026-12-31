package com.example.tacztactical.core.team;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoverySearchWindowTest {
    private static final UUID CAP = new UUID(1, 1), MG = new UUID(1, 2), FOCUS = new UUID(2, 1);
    private static final Foot START = new Foot(0, 0, 0);
    private static final Gate GATE = new Gate(TeamPhasePlanner.Status.NO_ACTIVE_FIRE, CAP, FOCUS,
            Set.of(CAP, MG), false, false, false, false, false, false);

    @Test void coversAllStablePoolsWithinBudgetIncludingOddWrapAndEmpty() {
        for (int n = 0; n <= 32; n++) {
            var search = new RecoverySearchWindow();
            var covered = new HashSet<Integer>();
            for (int round = 0; round < Math.max(1, (n + 1) / 2); round++) {
                var w = search.take(MG, FOCUS, START, n);
                assertFalse(w.includes(-1));
                assertFalse(w.includes(n));
                int checks = 0;
                for (int i = 0; i < n; i++) if (w.includes(i)) {
                    covered.add(i);
                    checks++;
                }
                assertEquals(Math.min(2, n), checks);
            }
            assertEquals(n, covered.size());
        }
    }

    @Test void cursorBelongsToOneMoverFocusAndStartAndHandlesRosterAndShrink() {
        var search = new RecoverySearchWindow();
        assertEquals(0, search.take(MG, FOCUS, START, 6).offset());
        assertEquals(0, search.take(CAP, FOCUS, START, 6).offset());
        assertEquals(2, search.take(MG, FOCUS, START, 6).offset());
        assertEquals(0, search.take(MG, FOCUS, START, 3).offset());
        assertEquals(0, search.take(MG, CAP, START, 4).offset());
        assertEquals(0, search.take(MG, CAP, new Foot(1, 0, 0), 4).offset());
        search.retain(Set.of(CAP));
        assertEquals(0, search.take(MG, CAP, new Foot(1, 0, 0), 4).offset());
        assertEquals(2, search.take(CAP, FOCUS, START, 6).offset());
    }

    private static Member member(int rounds, boolean aimed, boolean hard) {
        return new Member(MG.toString(), Role.MACHINE_GUNNER, 1,
                new Gun(new EngagementBand(11, 16), rounds, 75, true, false, false, false),
                new Contact(FOCUS.toString(), 40, aimed, true, false, false, 0), hard, 0, Map.of());
    }

    @Test void fiveRoundsAndOnlyPressureMaySeekButNotShootOrBypassSafeCover() {
        var book = new RecoveryManeuverPolicy();
        var mg = member(5, false, false);
        assertFalse(hasUsableLane(mg));
        assertFalse(book.eligibleStep(GATE, mg, EXPOSED, START, true, 1));
        var hide = new Destination(new Foot(2, 0, 0), 38, 30, true);
        assertFalse(book.grantRoute(GATE, mg, EXPOSED, START, false, hide, 1.01, 46, 1));
        assertTrue(book.grantRoute(GATE, mg, EXPOSED, START, false, hide, 1, 46, 1));
        assertEquals(31, book.active().until());
        assertEquals(6, exposureLimit(book.active()));
    }

    @Test void usableFireAndEmptyGunsStillCannotMove() {
        var book = new RecoveryManeuverPolicy();
        for (var mg : List.of(member(6, false, false), member(1, true, false))) {
            assertTrue(hasUsableLane(mg));
            assertFalse(book.eligibleStep(GATE, mg, EXPOSED, START, false, 1));
        }
        assertFalse(book.eligibleStep(GATE, member(0, false, false), EXPOSED, START, false, 1));
    }

    @Test void checkingTheTailDoesNotAuthorizeExposureOrBuyTime() {
        var search = new RecoverySearchWindow();
        assertFalse(search.take(MG, FOCUS, START, 4).includes(3));
        assertTrue(search.take(MG, FOCUS, START, 4).includes(3));
        var book = new RecoveryManeuverPolicy();
        var mg = member(5, false, true);
        var far = new Destination(new Foot(9, 0, 0), 31, 80, true);
        assertFalse(book.grantRoute(GATE, mg, SAFE, START, false, far, .01, 46, 15));
        assertTrue(book.grantRoute(GATE, mg, SAFE, START, false, far, 0, 46, 15));
        assertEquals(0, exposureLimit(book.active()));
        assertEquals(95, book.active().until());
        assertEquals(1, book.chain(FOCUS, MG).issued());
    }
}
