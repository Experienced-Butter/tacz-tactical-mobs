package com.example.tacztactical.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Per encounter, not persisted. No observation here authorizes a shot or contributes to a team floor. */
final class SupportWindow {
    static final int GRACE = 80; // longer than the 54-tick warning cycle and a typical reload
    enum State { LANE, BLOCKED, BUSY, UNKNOWN, EMPTY_RELOAD }
    enum Verdict { NONE, GRACE, LANE, RECENT_SHOT, EXPIRED }
    record Sample(String gun, Object hand, State state) {}
    private static final class Track {
        final String gun;
        final Object hand;
        long since, shot = -1;

        Track(Sample sample, long now) {
            gun = sample.gun();
            hand = sample.hand();
            since = now;
        }
    }

    private final Map<UUID, Track> tracks = new HashMap<>();
    private Set<UUID> roster = Set.of();
    private UUID leader, focus;
    private long sampled = -1;
    private Verdict verdict = Verdict.NONE;

    Verdict verdict() { return verdict; }

    void reset() {
        tracks.clear();
        sampled = -1;
        verdict = Verdict.NONE;
    }

    /** A late shot may renew the next tick, but must not split this tick's short-gun owners. */
    void fired(long now, UUID target, UUID shooter, Object hand) {
        Track track = tracks.get(shooter);
        if (track != null && track.hand == hand && focus.equals(target) && (now == sampled || now == sampled + 1)) {
            track.shot = track.since = now;
        }
    }

    Verdict sample(long now, UUID captain, UUID target, Set<UUID> members, Supplier<Map<UUID, Sample>> read) {
        if (captain == null || target == null) {
            reset();
            return Verdict.NONE;
        }
        if (!target.equals(focus) || !captain.equals(leader) || !roster.equals(members)) {
            reset();
            focus = target;
            leader = captain;
            roster = Set.copyOf(members);
        }
        if (now == sampled) return verdict;
        if (now != sampled + 1) tracks.clear(); // a higher-priority controller is not a negative sample
        sampled = now;
        var current = read.get();
        tracks.keySet().retainAll(current.keySet());
        boolean retained = false, lane = false, shot = false;
        for (var entry : current.entrySet()) {
            var id = entry.getKey();
            if (!members.contains(id)) continue;
            var sample = entry.getValue();
            Track track = tracks.get(id);
            if (track == null || track.hand != sample.hand() || !track.gun.equals(sample.gun())) {
                tracks.remove(id);
                if (sample.state() == State.EMPTY_RELOAD) continue; // cannot bootstrap with an empty gun
                tracks.put(id, track = new Track(sample, now));
            }
            // Only a current, physically clear lane renews support. UNKNOWN (stale report or an
            // unloaded ray sample) gets the initial bounded grace, but must not renew it forever.
            if (sample.state() == State.LANE) track.since = now;
            retained |= now - track.since < GRACE;
            lane |= sample.state() == State.LANE;
            shot |= track.shot >= 0 && now - track.shot < GRACE;
        }
        verdict = lane ? Verdict.LANE : shot ? Verdict.RECENT_SHOT : retained ? Verdict.GRACE
                : tracks.isEmpty() ? Verdict.NONE : Verdict.EXPIRED;
        return verdict;
    }
}
