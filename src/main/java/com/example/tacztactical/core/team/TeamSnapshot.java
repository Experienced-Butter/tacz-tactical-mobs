package com.example.tacztactical.core.team;

import com.example.tacztactical.core.AdvancePolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** One delivered command boundary, one contact. Only living and accounted-for members belong here. */
public record TeamSnapshot(long tick, boolean commanderAlive, Posture posture, boolean pinned,
                           List<Member> members, Window window, Optional<Opposition> opposition, Feint feint) {
    public enum Posture { FREE, DEFENSIVE, WITHDRAWING, INDEPENDENT }
    /** The caller owns this latch for the contact. AVAILABLE is an explicit opt-in, not the default. */
    public enum Feint { DISABLED, AVAILABLE, WAITING, FAILED, PURSUED, SPENT }
    public enum Route { FORWARD, BREACH, FLANK, REAR }

    public TeamSnapshot {
        if (tick < 0) throw new IllegalArgumentException("Negative tick");
        Objects.requireNonNull(posture);
        Objects.requireNonNull(window);
        Objects.requireNonNull(opposition);
        Objects.requireNonNull(feint);
        members = members.stream().sorted(Comparator.comparing(Member::id)).toList();
        for (int i = 1; i < members.size(); i++) {
            if (members.get(i - 1).id().equals(members.get(i).id()))
                throw new IllegalArgumentException("Duplicate member id");
        }
    }

    /** Ages are continuous observed intervals, not absolute world timestamps. Unknown is not quiet. */
    public record Window(boolean observed, long noDamage, long noProgress, long noBehaviorChange,
                         boolean effectiveSuppression) {
        public boolean stalled() {
            long threshold = AdvancePolicy.MUTUAL_QUIET_TICKS;
            return observed && !effectiveSuppression && noDamage >= threshold
                    && noProgress >= threshold && noBehaviorChange >= threshold;
        }
    }

    /** An observation-based estimate in healthy-member units and active guns; absent means unknown. */
    public record Opposition(double power, int activeGuns) {
        public Opposition {
            if (!(power > 0 && Double.isFinite(power)) || activeGuns < 0)
                throw new IllegalArgumentException("Invalid hostile estimate");
        }
    }

    /** Only prevalidated reachable, unoccupied, enemy-safe exits. ETA includes the planned travel. */
    public record Destination(Foot feet, double remainingDistance, int etaTicks, boolean hardCover,
                              boolean reliefWindow) {
        // A window is a route preference, never a firing lane in Contact or a support receipt.
        public Destination(Foot feet, double remainingDistance, int etaTicks, boolean hardCover) {
            this(feet, remainingDistance, etaTicks, hardCover, false);
        }
        public Destination {
            Objects.requireNonNull(feet);
            nonnegative(remainingDistance);
            if (etaTicks < 1) throw new IllegalArgumentException("Invalid ETA");
        }
    }

    /** Capacity excludes the chamber; rounds includes it. A missing gun is never ready or reloadable. */
    public record Gun(EngagementBand band, int rounds, int capacity, boolean ready, boolean warningOnly,
                      boolean reloading, boolean canReload) {
        public Gun {
            Objects.requireNonNull(band);
            if (capacity < 0 || rounds < 0 || rounds > (long) capacity + 1 || capacity == 0 && rounds != 0)
                throw new IllegalArgumentException("Invalid ammunition");
        }
        public boolean live() { return ready && !reloading && !warningOnly && rounds > 0; }
    }

    /** Lanes already include range, freshness and safety. sharedCover is a confirmed local conflict,
     * not merely a distance test. Sector is the stable key of the relevant threat area. */
    public record Contact(String sector, double distance, boolean aimedLane, boolean suppressionLane,
                          boolean sharedCover, boolean recentlyHit, double nearMissStress, boolean oppositeWall) {
        // Broad phase only. Opposite-wall evidence requires a real intervening cell and two near faces.
        public static final double WALL_RANGE = 4.5;

        // Ordinary proximity reports do not attest that a hard wall actually separates the bodies.
        public Contact(String sector, double distance, boolean aimedLane, boolean suppressionLane,
                       boolean sharedCover, boolean recentlyHit, double nearMissStress) {
            this(sector, distance, aimedLane, suppressionLane, sharedCover, recentlyHit, nearMissStress, false);
        }
        public Contact {
            if (sector.isBlank()) throw new IllegalArgumentException("Missing sector");
            nonnegative(distance);
            nonnegative(nearMissStress);
        }
    }

    public record Member(String id, Role role, double health, Gun gun, Contact contact, boolean hardCover,
                         long lastMoveTick, Map<Route, Destination> routes) {
        public Member {
            if (id.isBlank() || !(health > 0 && health <= 1)) throw new IllegalArgumentException("Invalid member");
            Objects.requireNonNull(role);
            Objects.requireNonNull(gun);
            Objects.requireNonNull(contact);
            routes = Map.copyOf(routes);
        }
        public boolean closeConflict() {
            return contact.sharedCover() && contact.distance() <= (contact.oppositeWall() ? Contact.WALL_RANGE : 2);
        }
    }

    private static void nonnegative(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid observation");
    }
}
