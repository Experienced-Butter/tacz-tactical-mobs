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
import java.util.function.Predicate;

/** One unarmed leg. Deliberately has neither an Assignment nor a shot/sector receipt. */
public final class RecoveryManeuverPolicy {
    public static final int MAX_ETA = 48, SEEK_ETA = 32, BACKOFF = 15;
    public static final int SCREENED_ADVANCE_ETA = 64, MAX_STEPS = 4;
    public static final int EXTENDED_ETA = 80, EXTRA_PATHS_PER_MOVER = 2;
    public enum Origin { SAFE, SCREENED, EXPOSED }
    /** Selection priority, never a fire or support order. */
    public enum Purpose { FORWARD, RELAY, REPOSITION, SEEK_COVER }
    public enum Outcome { RUN, RESAMPLE, STOP }

    /** A non-firing move still accounts for the whole line. Rear casualties are not linked
     * guns, cannot supply the quorum and have to be positively identified on every check. */
    public record Roster(Set<UUID> line, Set<UUID> linked) {
        public Roster {
            line = Set.copyOf(line);
            linked = Set.copyOf(linked);
        }

        public boolean complete(Set<UUID> currentLine, Predicate<UUID> settledCasualty) {
            if (!line.equals(currentLine) || !line.containsAll(linked)) return false;
            for (var id : line) if (!linked.contains(id) && !settledCasualty.test(id)) return false;
            return true;
        }
    }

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
    // Only a successful landing can be carried through a verified formal move. Never refund a grant.
    public record Chain(int issued, Foot landed) {
        private static final Chain EMPTY = new Chain(0, null);
        public boolean permits(Origin origin, Foot feet) {
            return issued < MAX_STEPS && feet != null && (issued == 0 || origin == Origin.SAFE && feet.equals(landed));
        }
    }
    private final Map<Key, Chain> history = new HashMap<>();
    // A yield is permission to compete in a fresh search, never a landing or a saved route.
    private final Set<Key> yielded = new HashSet<>();
    public Chain chain(UUID focus, UUID member) { return history.getOrDefault(new Key(focus, member), Chain.EMPTY); }
    public boolean retryPending(UUID focus, UUID member) { return yielded.contains(new Key(focus, member)); }
    public boolean permitsStart(UUID focus, UUID member, Origin origin, Foot feet) {
        var chain = chain(focus, member);
        return chain.permits(origin, feet) || feet != null && (origin == Origin.SAFE || origin == Origin.SCREENED)
                && chain.issued() < MAX_STEPS && retryPending(focus, member);
    }

    /** A covered formal advance may have been ordered against a different focus. Carry only
     * receipts at its exact departure cell; this is not a new landing for a failed recovery.
     * The caller verifies the live plan, movement, reservation and physical protection. */
    public int transferLanding(UUID mover, Foot departure, Destination ordered, Foot actual) {
        if (active != null || mover == null || departure == null || ordered == null || !ordered.hardCover()
                || !ordered.feet().equals(actual) || departure.equals(actual)) return 0;
        int changed = 0;
        for (var entry : history.entrySet()) {
            var chain = entry.getValue();
            if (mover.equals(entry.getKey().member()) && departure.equals(chain.landed()) && chain.issued() < MAX_STEPS) {
                entry.setValue(new Chain(chain.issued(), actual));
                changed++;
            }
        }
        return changed;
    }

    private Lease active;
    private long nextSearch;

    public Lease active() { return active; }
    public boolean available(long now) { return active == null && now >= nextSearch; }
    public void defer(long now) { nextSearch = Math.max(nextSearch, now + BACKOFF); }
    public void finish(long now) { active = null; defer(now); }

    /** Unknown, hazardous, exposed, late and stalled exits fail closed. A yield never refunds a step. */
    public boolean interrupt(long now, String reason, int exposedTicks) {
        boolean allow = active != null && now > active.start() && now < active.until()
                && active.origin() != Origin.EXPOSED && exposedTicks == 0
                && chain(active.focus(), active.mover()).issued() < MAX_STEPS
                && ("stationary_lane_restored".equals(reason) || "reservation_lost".equals(reason)
                    || "command_preempted".equals(reason));
        if (allow) yielded.add(new Key(active.focus(), active.mover()));
        finish(now);
        return allow;
    }

    /** Only the director's measured, protected arrival can produce a landing receipt. */
    public void finish(long now, Foot actual, boolean protectedHere) {
        if (active != null && now > active.start() && active.check(now, true,
                active.destination().feet().equals(actual), protectedHere) == Outcome.RESAMPLE) {
            history.computeIfPresent(new Key(active.focus(), active.mover()), (k, old) -> new Chain(old.issued(), actual));
        }
        finish(now);
    }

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
        return (origin == Origin.SAFE && m.hardCover() || origin == Origin.SCREENED)
                && ready(gate, m, busy, now);
    }

    public boolean eligibleForCover(Gate gate, Member m, Origin origin, boolean busy, long now) {
        return origin != null && (origin == Origin.SAFE) == m.hardCover() && ready(gate, m, busy, now);
    }

    private boolean ready(Gate gate, Member m, boolean busy, long now) {
        return fitToMove(gate, m, busy, now) && chain(gate.focus(), UUID.fromString(m.id())).issued() < 2;
    }

    // The same veto applies to the squad and the mover. A clear pressure ray alone
    // cannot keep a live gun on station below the planner's six-round minimum.
    public static boolean hasUsableLane(Member m) {
        return m.gun().live() && (m.contact().aimedLane() || m.contact().suppressionLane() && m.gun().rounds() >= 6);
    }

    private boolean fitToMove(Gate gate, Member m, boolean busy, long now) {
        if (!available(now) || !gate.open() || busy || !m.gun().live() || m.closeConflict()
                || m.health() <= MovementThreatPolicy.LOW_HEALTH || m.contact().recentlyHit()
                || m.contact().nearMissStress() >= MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD
                || hasUsableLane(m)
                || !m.contact().sector().equals(gate.focus().toString())) return false;
        var id = UUID.fromString(m.id());
        return gate.linked().contains(id) && (m.role() == Role.CAPTAIN) == id.equals(gate.captain());
    }

    public boolean eligibleStep(Gate gate, Member m, Origin origin, Foot feet, boolean busy, long now) {
        return origin != null && (origin == Origin.SAFE) == m.hardCover() && fitToMove(gate, m, busy, now)
                && permitsStart(gate.focus(), UUID.fromString(m.id()), origin, feet);
    }

    public static boolean destination(Member m, Origin origin, Destination dest, double exposed) {
        return dest != null && dest.hardCover() && dest.etaTicks() <= MAX_ETA
                && dest.remainingDistance() + .5 < m.contact().distance()
                && dest.remainingDistance() >= m.gun().band().ideal() && !FocusPolicy.immediateThreat(dest.remainingDistance())
                && exposed >= 0 && (origin == Origin.SAFE && exposed <= 1.5 || origin == Origin.SCREENED && exposed == 0);
    }

    public boolean grant(Gate gate, Member m, Origin origin, boolean busy, Destination dest, double exposed, long now) {
        if (!eligible(gate, m, origin, busy, now) || !destination(m, origin, dest, exposed)) return false;
        return issue(gate, m, origin, dest, now);
    }

    public static int maxEta(Origin origin) { return origin == Origin.EXPOSED ? SEEK_ETA : MAX_ETA; }
    public static int exposureTicks(Origin origin) {
        return switch (origin) { case SAFE -> 8; case SCREENED -> 0; case EXPOSED -> 6; };
    }

    // Unverified fallback proposals retain conservative geometry. For fully checked routes
    // routePurpose can also consider crossing the preferred radius.
    // Half a cell of radial slack admits lateral moves from an off-centre starting position.
    public static Purpose purpose(Origin origin, EngagementBand band, double here, double remaining) {
        if (band == null || remaining < Math.min(band.ideal(), here - .5)) return null;
        return geometry(origin, band, here, remaining);
    }

    private static Purpose geometry(Origin origin, EngagementBand band, double here, double remaining) {
        if (origin == null || !Double.isFinite(here) || !Double.isFinite(remaining)
                || here <= FocusPolicy.IMMEDIATE_THREAT_RANGE_BLOCKS || remaining <= FocusPolicy.IMMEDIATE_THREAT_RANGE_BLOCKS
                || band == null) return null;
        if (origin == Origin.EXPOSED) return Purpose.SEEK_COVER;
        if (remaining + .5 < here) return Purpose.FORWARD;
        return remaining <= here + 2 ? Purpose.REPOSITION : null;
    }

    public static boolean coverDestination(Member m, Origin origin, Destination dest, double exposed) {
        if (dest == null || !dest.hardCover() || dest.etaTicks() > maxEta(origin)
                || purpose(origin, m.gun().band(), m.contact().distance(), dest.remainingDistance()) == null) return false;
        return withinExposure(origin, exposed);
    }

    private static boolean withinExposure(Origin origin, double exposed) {
        return exposed >= 0 && exposed <= switch (origin) {
            case SAFE -> 1.5;
            case SCREENED -> 0;
            case EXPOSED -> 1.0;
        };
    }

    public boolean grantCover(Gate gate, Member m, Origin origin, boolean busy, Destination dest, double exposed, long now) {
        if (!eligibleForCover(gate, m, origin, busy, now) || !coverDestination(m, origin, dest, exposed)) return false;
        return issue(gate, m, origin, dest, now);
    }

    // Chain length and the immediate-threat boundary still cap a relay.
    public static Purpose stepPurpose(Origin origin, EngagementBand band, double here, double remaining, int issued) {
        if (issued > 0 && origin != Origin.SAFE) return null;
        if (band == null || remaining < band.ideal() - 2 || origin == Origin.EXPOSED && remaining < band.ideal()) return null;
        return routePurpose(origin, band, here, remaining, issued);
    }

    // Only permitsStart can admit a subsequent SCREENED start (a preemption, not an arrival).
    public static Purpose routePurpose(Origin origin, EngagementBand band, double here, double remaining, int issued) {
        if (issued < 0 || issued >= MAX_STEPS || issued > 0 && origin == Origin.EXPOSED) return null;
        var ordinary = geometry(origin, band, here, remaining);
        if ((origin == Origin.SAFE || origin == Origin.SCREENED) && Double.isFinite(here) && Double.isFinite(remaining)
                && remaining + .5 < here && ordinary == Purpose.FORWARD)
            return issued == 0 && remaining >= band.ideal() ? Purpose.FORWARD : Purpose.RELAY;
        return issued < 2 ? ordinary : null;
    }

    /** Fire ceiling is the actual role/environment limit, not the gun's ideal positioning band. */
    public static boolean useful(Purpose purpose, double here, double remaining, int fireRange) {
        if (purpose == null || fireRange <= 0 || !Double.isFinite(here) || !Double.isFinite(remaining)) return false;
        if (purpose == Purpose.SEEK_COVER || here <= fireRange) return true;
        return remaining <= fireRange || purpose != Purpose.REPOSITION && here - remaining >= 1.5;
    }

    public static int stepMaxEta(Origin origin, Purpose purpose) {
        return origin != Origin.EXPOSED && (purpose == Purpose.FORWARD || purpose == Purpose.RELAY)
                ? SCREENED_ADVANCE_ETA : maxEta(origin);
    }

    public static int exposureLimit(Lease lease) {
        return lease.destination().etaTicks() > MAX_ETA ? 0 : exposureTicks(lease.origin());
    }

    /** Extra path budget is reserved for substantial, fully protected advances only. */
    public static int routeMaxEta(Origin origin, Purpose purpose, double gain) {
        return (origin == Origin.SAFE || origin == Origin.SCREENED)
                && (purpose == Purpose.FORWARD || purpose == Purpose.RELAY) && Double.isFinite(gain) && gain >= 2
                ? EXTENDED_ETA : stepMaxEta(origin, purpose);
    }

    public static boolean routeCost(Origin origin, Purpose purpose, Destination dest, double exposed, double here) {
        if (dest == null || dest.etaTicks() <= SCREENED_ADVANCE_ETA) return stepCost(origin, purpose, dest, exposed);
        return dest.hardCover() && exposed == 0 && dest.remainingDistance() > FocusPolicy.IMMEDIATE_THREAT_RANGE_BLOCKS
                && dest.etaTicks() <= routeMaxEta(origin, purpose, here - dest.remainingDistance());
    }

    public static int repathCeiling(Lease lease) {
        int eta = lease.destination().etaTicks();
        return eta > SCREENED_ADVANCE_ETA ? EXTENDED_ETA : eta > MAX_ETA ? SCREENED_ADVANCE_ETA : maxEta(lease.origin());
    }

    /** Recheck on every path change. A long lease stays zero-exposure even on the last short segment. */
    public static boolean stepCost(Origin origin, Purpose purpose, Destination dest, double exposed) {
        return origin != null && purpose != null && dest != null && dest.hardCover()
                && (origin == Origin.EXPOSED) == (purpose == Purpose.SEEK_COVER)
                && dest.etaTicks() <= stepMaxEta(origin, purpose) && withinExposure(origin, exposed)
                && (dest.etaTicks() <= MAX_ETA || exposed == 0);
    }

    public boolean grantStep(Gate gate, Member m, Origin origin, Foot feet, boolean busy, Destination dest,
                             double exposed, long now) {
        if (!eligibleStep(gate, m, origin, feet, busy, now) || dest == null || dest.feet().equals(feet)) return false;
        var purpose = stepPurpose(origin, m.gun().band(), m.contact().distance(), dest.remainingDistance(),
                chain(gate.focus(), UUID.fromString(m.id())).issued());
        return stepCost(origin, purpose, dest, exposed) && issue(gate, m, origin, dest, now);
    }

    public boolean grantRoute(Gate gate, Member m, Origin origin, Foot feet, boolean busy, Destination dest,
                              double exposed, int fireRange, long now) {
        if (!eligibleStep(gate, m, origin, feet, busy, now) || dest == null || dest.feet().equals(feet)) return false;
        double here = m.contact().distance();
        var purpose = routePurpose(origin, m.gun().band(), here, dest.remainingDistance(),
                chain(gate.focus(), UUID.fromString(m.id())).issued());
        return useful(purpose, here, dest.remainingDistance(), fireRange) && routeCost(origin, purpose, dest, exposed, here)
                && issue(gate, m, origin, dest, now);
    }

    private boolean issue(Gate gate, Member m, Origin origin, Destination dest, long now) {
        UUID id = UUID.fromString(m.id());
        yielded.remove(new Key(gate.focus(), id));
        history.put(new Key(gate.focus(), id), new Chain(chain(gate.focus(), id).issued() + 1, null));
        active = new Lease(gate.captain(), gate.focus(), gate.linked(), id, dest, origin, now, now + dest.etaTicks());
        return true;
    }
}
