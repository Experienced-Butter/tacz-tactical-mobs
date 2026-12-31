package com.example.tacztactical.core.team;

import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.TeamSnapshot.Destination;
import com.example.tacztactical.core.team.TeamSnapshot.Member;

import java.util.*;

/** One unarmed leg. Deliberately has neither an Assignment nor a shot/sector receipt. */
public final class RecoveryManeuverPolicy {
    public static final int MAX_ETA = 48, BACKOFF = 15;
    public enum Origin { SAFE, SCREENED, EXPOSED }
    public enum Outcome { RUN, RESAMPLE, STOP }
    public record Gate(TeamPhasePlanner.Status status, UUID captain, UUID focus, Set<UUID> linked,
                       boolean formal, boolean preparing, boolean cqb, boolean withdrawing,
                       boolean danger, boolean hasLane) {
        public Gate { linked = Set.copyOf(linked); }
        public boolean open() {
            return status == TeamPhasePlanner.Status.NO_ACTIVE_FIRE && captain != null && focus != null
                    && linked.contains(captain) && linked.size() >= WithdrawalPolicy.MIN_TEAM
                    && !formal && !preparing && !cqb && !withdrawing && !danger && !hasLane;
        }
    }
    public record Lease(UUID issuer, UUID focus, Set<UUID> linked, UUID mover, Destination destination,
                        Origin origin, long start, long until) {
        public boolean current(UUID captain, UUID target, Set<UUID> team, long now) {
            return now >= start && now < until && issuer.equals(captain) && focus.equals(target) && linked.equals(team);
        }
        public Outcome check(long now, boolean safe, boolean arrived, boolean protectedHere) {
            if (now < start || now >= until || !safe) return Outcome.STOP;
            if (!arrived) return Outcome.RUN;
            return protectedHere ? Outcome.RESAMPLE : Outcome.STOP;
        }
    }
    private record Key(UUID focus, UUID member) {}
    private final Map<Key, Integer> attempts = new HashMap<>();
    private Lease active;
    private long nextSearch;

    public Lease active() { return active; }
    public boolean available(long now) { return active == null && now >= nextSearch; }
    public void defer(long now) { nextSearch = Math.max(nextSearch, now + BACKOFF); }
    public void finish(long now) { active = null; defer(now); }

    // A distant obstruction, friendly body, unknown chunk or soft block is not a protected origin.
    public static boolean screened(Field field, Point feet, List<Point> threats) {
        if (threats.isEmpty()) return false;
        for (var enemy : threats) for (double height : new double[]{Stance.STANDING.eyeHeight, Stance.STANDING.torsoHeight}) {
            var from = new Point(feet.x(), feet.y() + height, feet.z());
            double dx = enemy.x() - from.x(), dy = enemy.y() - from.y(), dz = enemy.z() - from.z();
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length <= 4) return false;
            double k = 4 / length;
            var near = new Point(from.x() + k * dx, from.y() + k * dy, from.z() + k * dz);
            if (CoverTactics.ray(field, from, near) != Sight.BLOCKED) return false;
        }
        return true;
    }

    public boolean eligible(Gate gate, Member m, Origin origin, boolean busy, long now) {
        if (!available(now) || !gate.open() || busy || !m.gun().live() || m.closeConflict()
                || m.health() <= MovementThreatPolicy.LOW_HEALTH || m.contact().recentlyHit()
                || m.contact().nearMissStress() >= MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD
                || m.contact().aimedLane() || m.contact().suppressionLane()
                || !m.contact().sector().equals(gate.focus().toString())
                || !(origin == Origin.SAFE && m.hardCover() || origin == Origin.SCREENED)) return false;
        var id = UUID.fromString(m.id());
        return gate.linked().contains(id) && (m.role() == Role.CAPTAIN) == id.equals(gate.captain())
                && attempts.getOrDefault(new Key(gate.focus(), id), 0) < 2;
    }

    public static boolean destination(Member m, Origin origin, Destination dest, double exposed) {
        return dest != null && dest.hardCover() && dest.etaTicks() <= MAX_ETA
                && dest.remainingDistance() + .5 < m.contact().distance()
                && dest.remainingDistance() >= m.gun().band().ideal() && !FocusPolicy.immediateThreat(dest.remainingDistance())
                && exposed >= 0 && (origin == Origin.SAFE && exposed <= 1.5 || origin == Origin.SCREENED && exposed == 0);
    }

    public boolean grant(Gate gate, Member m, Origin origin, boolean busy, Destination dest, double exposed, long now) {
        if (!eligible(gate, m, origin, busy, now) || !destination(m, origin, dest, exposed)) return false;
        UUID id = UUID.fromString(m.id());
        attempts.merge(new Key(gate.focus(), id), 1, Integer::sum);
        active = new Lease(gate.captain(), gate.focus(), gate.linked(), id, dest, origin, now, now + dest.etaTicks());
        return true;
    }
}
