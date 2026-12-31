package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.Foot;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.EXTRA_PATHS_PER_MOVER;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.SCREENED_ADVANCE_ETA;

/** Per squad. Rotate only expensive candidate checks; never retain a route or authorization. */
public final class RecoverySearchWindow {
    private record Cursor(UUID focus, Foot start, int next) {}
    private final Map<UUID, Cursor> cursors = new HashMap<>();

    /** One mover, one decision. Same-cell candidates have already been removed, so a match
     * in the squad's current feet must be an ally, even without a cover reservation. */
    public static final class Pool {
        public static final int ALLY = -2, ORDINARY = -1;
        private final Set<Foot> squadFeet;
        private int extended;

        public Pool(Set<Foot> squadFeet) { this.squadFeet = Set.copyOf(squadFeet); }

        public int ordinal(Foot hide, int lowerBound) {
            if (squadFeet.contains(hide)) return ALLY;
            return lowerBound > SCREENED_ADVANCE_ETA ? extended++ : ORDINARY;
        }

        public int size() { return extended; }
    }

    public record Window(int offset, int size) {
        public boolean includes(int ordinal) {
            return ordinal >= 0 && ordinal < size && Math.floorMod(ordinal - offset, size) < EXTRA_PATHS_PER_MOVER;
        }
    }

    public void retain(Set<UUID> members) { cursors.keySet().retainAll(members); }

    /** Call once per eligible mover after cheap filters. New focus/feet restart nearest-first.
     * Wrap the last slot for an odd-sized or shrinking pool instead of wasting a search. */
    public Window take(UUID mover, UUID focus, Foot start, int size) {
        if (size <= EXTRA_PATHS_PER_MOVER) {
            cursors.remove(mover);
            return new Window(0, size);
        }
        var old = cursors.get(mover);
        int offset = old != null && old.focus.equals(focus) && old.start.equals(start) && old.next < size ? old.next : 0;
        cursors.put(mover, new Cursor(focus, start, (offset + EXTRA_PATHS_PER_MOVER) % size));
        return new Window(offset, size);
    }
}
