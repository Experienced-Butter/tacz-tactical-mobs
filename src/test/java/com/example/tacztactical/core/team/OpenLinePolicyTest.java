package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenLinePolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class OpenLinePolicyTest {
    private static final XZ EAST = new XZ(40, 0);

    private static List<Soldier> roster(int n) {
        var soldiers = new ArrayList<Soldier>();
        for (int i = 0; i < n; i++) soldiers.add(new Soldier(new UUID(0, i), i, new XZ(0, 0), true));
        return soldiers;
    }

    @Test void oddAndEvenLinesAreSymmetricAndPerpendicularForEveryBearing() {
        for (int n = 2; n <= 9; n++) for (int d = 0; d < 360; d++) {
            double x = Math.cos(Math.toRadians(d)), z = Math.sin(Math.toRadians(d));
            var line = layout(null, roster(n), new XZ(40*x, 40*z));
            assertEquals(x, line.front().x(), 1e-10);
            assertEquals(z, line.front().z(), 1e-10);
            var sorted = line.stations().values().stream().sorted(Comparator.comparingInt(Station::index)).toList();
            assertEquals(n, sorted.size());
            XZ last = null;
            for (int i = 0; i < n; i++) {
                var s = sorted.get(i);
                assertEquals(0, x*s.ideal().x() + z*s.ideal().z(), 1e-9);
                assertEquals(-sorted.get(n-1-i).offset(), s.offset(), 1e-9);
                if (i > 0) assertEquals(3.5, s.ideal().distance(sorted.get(i-1).ideal()), 1e-9);
                var cell = goal(s, line.front(), ignored -> true);
                assertNotNull(cell);
                if (last != null) assertTrue((cell.z()-last.z())*x - (cell.x()-last.x())*z >= 2.5 - 1e-8);
                last = cell;
            }
        }
    }

    @Test void arrivalAndTurnHysteresisDoNotChaseMovingCentroid() {
        var team = roster(5);
        var first = layout(null, team, EAST);
        var moved = team.getFirst();
        team.set(0, new Soldier(moved.id(), moved.slot(), new XZ(3, 6), true));
        Collections.reverse(team);
        assertSame(first, layout(first, team, new XZ(40, 10)));
        var rotated = layout(first, team, new XZ(0, 40));
        assertNotSame(first, rotated);
        assertEquals(first.center(), rotated.center());
        assertEquals(new XZ(0, 1), rotated.front());
        assertEquals(0, rotated.stations().get(moved.id()).index());
        assertTrue(settled(false, .45));
        assertFalse(settled(false, .7));
        assertTrue(settled(true, .7));
        assertFalse(settled(true, .91));
    }

    @Test void lossesDoNotReserveSlotsOrPullTheCenter() {
        var team = roster(5);
        var before = layout(null, team, EAST);
        team.set(2, new Soldier(team.get(2).id(), 2, new XZ(200, 12), false));
        team.removeFirst();
        var after = layout(before, team, EAST);
        assertEquals(new XZ(0, 0), after.center());
        assertFalse(after.stations().containsKey(team.get(1).id()));
        assertEquals(List.of(-3.5, 0., 3.5), after.stations().values().stream().map(Station::offset).sorted().toList());
        assertNull(layout(before, roster(1), EAST));
    }

    @Test void rejectsStaleMissingNonPlainAndUnauthorizedContacts() {
        assertTrue(authorized(true, true, EAST, 88, 100));
        assertFalse(authorized(false, true, EAST, 100, 100));
        assertFalse(authorized(true, false, EAST, 100, 100));
        assertFalse(authorized(true, true, null, 100, 100));
        assertFalse(authorized(true, true, EAST, 87, 100));
        assertFalse(authorized(true, true, EAST, 101, 100));
        assertFalse(authorized(true, true, new XZ(Double.NaN, 4), 99, 100));
        assertNull(layout(null, roster(3), new XZ(0, 0)));
        assertNull(layout(null, roster(3), new XZ(10, 0)));
    }

    @Test void onlyUsesSafeAlternativesInsideTheAssignedStrip() {
        var line = layout(null, roster(3), EAST);
        var middle = line.stations().get(new UUID(0, 1));
        var nearest = goal(middle, line.front(), ignored -> true);
        var alternate = goal(middle, line.front(), p -> !p.equals(nearest));
        assertNotNull(alternate);
        assertNotEquals(nearest, alternate);
        assertTrue(Math.abs(alternate.z()) <= .5);
        assertNull(goal(middle, line.front(), p -> Math.abs(p.z()) > .5));
        assertNull(goal(middle, line.front(), p -> false));
        assertNotNull(goal(line.stations().get(new UUID(0, 0)), line.front(), p -> p.z() < -2));
    }

    @Test void aRealSquadAdvanceCanRebaseWithoutTickByTickDrift() {
        var team = roster(4);
        var before = layout(null, team, EAST);
        var moved = team.stream().map(s -> new Soldier(s.id(), s.slot(), new XZ(8, 0), true)).toList();
        var after = layout(before, moved, EAST);
        assertEquals(new XZ(8, 0), after.center());
        assertSame(after, layout(after, moved, EAST));
    }

    @Test void shiftingLinePreservesBearingSpacingAndOffsetsForEveryMember() {
        for (int n = 2; n <= 7; n++) {
            var base = layout(null, roster(n), EAST);
            for (double shift : new double[]{-7, -3.5, 2, 16}) {
                var moved = shifted(base, shift);
                assertEquals(base.front(), moved.front());
                assertEquals(base.center().x(), moved.center().x(), 1e-9);
                assertEquals(base.center().z() + shift, moved.center().z(), 1e-9);
                var ordered = moved.stations().values().stream()
                        .sorted(Comparator.comparingInt(Station::index)).toList();
                assertEquals(n, ordered.size());
                for (int i = 0; i < n; i++) {
                    var old = base.stations().get(roster(n).get(i).id());
                    var now = ordered.get(i);
                    assertEquals(old.offset(), now.offset(), 1e-9);
                    assertEquals(old.ideal().z() + shift, now.ideal().z(), 1e-9);
                    if (i > 0) assertEquals(3.5, now.ideal().distance(ordered.get(i - 1).ideal()), 1e-9);
                }
            }
            assertSame(base, shifted(base, 0));
            assertSame(base, shifted(base, Double.NaN));
        }
    }
}
