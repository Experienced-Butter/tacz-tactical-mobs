package com.example.tacztactical.core.team;

import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamPhasePlan.Duty;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadPolicy.Decision.*;

/** One unarmed, non-renewable retreat at a time per squad command. No world access, gun actions or fire orders. */
public final class OpenReloadPolicy {
    public static final int MIN_WINDOW = 20, MAX_TICKS = 40;
    public static final double GAIN = 6, MAX_TRAVEL = 10;

    public enum HardCover { UNCHECKED, HERE, REACHABLE, UNAVAILABLE }
    public enum Decision {
        GRANTED, MOVE, COMPLETED, STANDOFF, HARD_COVER_FIRST, TEAM_EMPTY, COMMAND_LOST,
        PLAN_CHANGED, BUSY, UNFIT, GUN_UNAVAILABLE, NOT_LOW, NO_WINDOW, NO_COVERAGE,
        UNSAFE_ROUTE, TIMED_OUT, DISTANCE_LIMIT, START_FAILED, INTERRUPTED, STALE_REQUEST,
        SAMPLE_GAP, ALREADY_MOVED;

        public boolean suggestWithdraw() { return this == TEAM_EMPTY; }
    }

    /** available excludes conflicting orders, other reloads, withdrawal and danger. teamEmpty is a
     * positive roster observation, never inferred from an empty or partial set of support candidates. */
    public record Gate(UUID commandId, UUID focus, boolean commandValid, boolean captainAlive,
                       boolean available, boolean teamEmpty, TeamPhasePlan plan) {}

    /** functional means the same supported, drawn weapon; independent of its own reload and shot cooldown. */
    public record Gun(String weapon, WeaponCategory category, int magazine, int capacity,
                      boolean chambered, boolean reloading, boolean functional) {
        public long loaded() { return (long) magazine + (chambered ? 1 : 0); }
        private boolean valid() {
            return functional && weapon != null && !weapon.isBlank() && category != null
                    && category != WeaponCategory.UNKNOWN && capacity > 0 && magazine >= 0 && magazine <= capacity;
        }
        public boolean low() { return valid() && 3 * loaded() <= capacity; }
        private boolean sameWeapon(Gun other) {
            return weapon.equals(other.weapon) && category == other.category && capacity == other.capacity;
        }
    }

    public record Condition(boolean alive, double health, boolean recentlyHit, double stress, Gun gun) {
        private boolean fit() {
            return alive && health > MovementThreatPolicy.LOW_HEALTH && health <= 1 && !recentlyHit
                    && stress >= 0 && stress < MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD;
        }
    }

    /** For the assigned duty only: settled stationary pose, current safe lane and fixed real shot.
     * readyInTicks: 0 ready now, positive only for known pacing/shot cooldown, negative otherwise. */
    public record Support(Condition shooter, boolean posed, boolean lane, long readyInTicks, Long shot) {
        private boolean covers(Assignment duty, long issuedAt, long now, int remaining) {
            if (shooter == null || !shooter.fit() || !posed || !lane || readyInTicks < 0
                    || !ExposureOfferPolicy.supports(true, issuedAt, shot, now)
                    || readyInTicks >= ExposureOfferPolicy.SHOT_TTL - (now - shot)) return false;
            Gun gun = shooter.gun;
            if (gun == null || !gun.valid() || gun.reloading || gun.loaded() < duty.minimumRounds()) return false;
            // HOLD suppression is paced at >=4 ticks, aimed fire at >=2. Retain the planner's reserve.
            int budget = duty.duty() == Duty.SUPPRESS ? (remaining + 1) / 2 : remaining;
            return gun.loaded() >= TeamPhasePlanner.supportBudget(gun.capacity, budget);
        }
    }

    public record XZ(double x, double z) {
        private double distance(XZ other) { return Math.hypot(x - other.x, z - other.z); }
    }

    /** Only a fresh observed threat. safe certifies the actual route (ground, bounds, hazards, comms),
     * not just its endpoint. Runtime must recheck it before each move and stop at the travel cap. */
    public record Route(HardCover cover, XZ position, XZ threat, boolean safe) {
        private double range() { return position == null || threat == null ? Double.NaN : position.distance(threat); }

        private boolean validRange() {
            double d = range();
            return Double.isFinite(d) && !FocusPolicy.immediateThreat(d) && d + GAIN > d;
        }

        /** Fixed horizontal intent for route validation; not a path or a hard-cover claim. */
        public XZ goal() {
            if (!validRange()) return null;
            double d = range();
            return new XZ(position.x + (position.x - threat.x) / d * GAIN,
                    position.z + (position.z - threat.z) / d * GAIN);
        }
    }

    public record Frame(long now, Gate gate, UUID requester, Condition mover, boolean canMove,
                        boolean reloadReady, Route route, Map<UUID, Support> support) {
        public Frame { support = support == null ? Map.of() : Map.copyOf(support); }
    }

    public record Lease(long requestId, UUID commandId, UUID focus, UUID requester, long start, long until,
                        double startRange, double targetRange, XZ goal, boolean started, double travelled,
                        Set<UUID> coverers) {
        public Lease { coverers = Set.copyOf(coverers); }
        public boolean countsAsFire() { return false; }
    }

    private final Map<UUID, Gun> spent = new HashMap<>();
    private Lease active;
    private long sequence, lastTick = -1;
    private TeamPhasePlan hold;
    private Gun before;
    private XZ previous;

    public Lease active() { return active; }
    public boolean blocksFire(UUID id) { return active != null && active.requester.equals(id); }
    /** A spent retreat prevents another retreat, never a return to ordinary fire. */
    public boolean awaitingRearm(UUID id) { return spent.containsKey(id); }

    /** A cancelled or timed-out retreat cannot become a new leg just because the plan changed.
     * Also call after a real reload that finishes outside the lease (e.g. after reaching standoff). */
    public void observeRearmed(UUID id, Gun gun) {
        Gun original = spent.get(id);
        if (original != null && !blocksFire(id) && gun != null && gun.valid() && original.sameWeapon(gun)
                && !gun.reloading && !gun.low()) spent.remove(id);
    }

    /** GRANTED reserves the member for a single start attempt. Only MOVE from tick permits navigation. */
    public Decision request(Frame f) {
        if (active != null) return BUSY;
        Decision veto = check(f);
        if (veto != null) return veto;
        Gun gun = f.mover.gun;
        if (!f.reloadReady || gun.reloading) return GUN_UNAVAILABLE;
        if (!gun.low()) return NOT_LOW;
        if (spent.containsKey(f.requester)) return ALREADY_MOVED;
        TeamPhasePlan plan = f.gate.plan;
        long window = Math.min(MAX_TICKS, plan.leaseTicks() - (f.now - plan.issuedAt()));
        if (window < MIN_WINDOW || f.now <= lastTick || f.now > Long.MAX_VALUE - window) return NO_WINDOW;
        var coverers = coverage(f, (int) window);
        if (coverers.isEmpty()) return NO_COVERAGE;
        double range = f.route.range();
        active = new Lease(++sequence, f.gate.commandId, f.gate.focus, f.requester, f.now, f.now + window,
                range, range + GAIN, f.route.goal(), false, 0, coverers);
        hold = plan;
        before = gun;
        previous = f.route.position;
        lastTick = f.now;
        return GRANTED;
    }

    /** Acknowledge with a fresh post-request snapshot in the grant tick, then revalidate every tick.
     * Losing the lease never cancels a physical reload or grants permission to shoot. */
    public Decision tick(long requestId, Frame f) {
        Lease a = active;
        if (a == null || requestId != a.requestId) return STALE_REQUEST;
        if (f == null) return end(SAMPLE_GAP);
        if (f.now >= a.until) return end(TIMED_OUT);
        if (f.now != (a.started ? lastTick + 1 : a.start)) return end(SAMPLE_GAP);
        lastTick = f.now;
        Decision veto = check(f);
        if (veto != null) return end(veto);
        if (!a.commandId.equals(f.gate.commandId) || !a.focus.equals(f.gate.focus)
                || !a.requester.equals(f.requester) || !hold.equals(f.gate.plan)) return end(PLAN_CHANGED);
        var gun = f.mover.gun;
        if (!before.sameWeapon(gun)) return end(GUN_UNAVAILABLE);
        if (!gun.reloading) {
            if (!a.started) return end(START_FAILED);
            if (gun.loaded() <= before.loaded()) return end(INTERRUPTED);
            cancel();
            observeRearmed(a.requester, gun);
            return COMPLETED;
        }
        var r = f.route;
        double travelled = a.travelled + previous.distance(r.position);
        if (travelled >= MAX_TRAVEL) return end(DISTANCE_LIMIT);
        if (r.range() >= a.targetRange || r.position.distance(a.goal) <= .5) return end(STANDOFF);
        // Never follow a frozen goal towards a threat which has crossed behind the mover.
        double dot = (a.goal.x - r.position.x) * (r.position.x - r.threat.x)
                + (a.goal.z - r.position.z) * (r.position.z - r.threat.z);
        if (!(dot > 0)) return end(UNSAFE_ROUTE);
        var coverers = coverage(f, (int) (a.until - f.now));
        if (coverers.isEmpty()) return end(NO_COVERAGE);
        if (!a.started) spent.put(a.requester, before);
        active = new Lease(a.requestId, a.commandId, a.focus, a.requester, a.start, a.until, a.startRange,
                a.targetRange, a.goal, true, travelled, coverers);
        previous = r.position;
        return MOVE;
    }

    /** Local orders only. On disband the command owner discards this policy instance. */
    public void cancel() {
        active = null;
        hold = null;
        previous = null;
        before = null;
    }

    private Decision end(Decision reason) { cancel(); return reason; }

    private static Decision check(Frame f) {
        if (f == null || f.gate == null) return COMMAND_LOST;
        Gate gate = f.gate;
        if (!gate.commandValid || !gate.captainAlive || gate.commandId == null || gate.focus == null) return COMMAND_LOST;
        if (f.route == null || f.route.cover != HardCover.UNAVAILABLE) return HARD_COVER_FIRST;
        if (gate.teamEmpty) return TEAM_EMPTY;
        if (!gate.available) return BUSY;
        if (f.requester == null || !f.canMove || f.mover == null || !f.mover.fit()) return UNFIT;
        if (f.mover.gun == null || !f.mover.gun.valid()) return GUN_UNAVAILABLE;
        TeamPhasePlan plan = gate.plan;
        if (plan == null || plan.phase() != TeamPhasePlan.Phase.HOLD_FIRE || f.now < plan.issuedAt()
                || f.now - plan.issuedAt() >= plan.leaseTicks()) return NO_WINDOW;
        var order = plan.assignments().get(f.requester.toString());
        if (order == null || !order.sector().equals(gate.focus.toString())) return BUSY;
        for (var a : plan.assignments().values()) {
            if (a.duty() != Duty.OVERWATCH && a.duty() != Duty.SUPPRESS && a.duty() != Duty.AIMED_FIRE) return BUSY;
        }
        if (!f.route.safe || !f.route.validRange()) return UNSAFE_ROUTE;
        return null;
    }

    private static Set<UUID> coverage(Frame f, int remaining) {
        var result = new HashSet<UUID>();
        var plan = f.gate.plan;
        String sector = f.gate.focus.toString();
        boolean suppressing = false;
        for (var entry : f.support.entrySet()) {
            UUID id = entry.getKey();
            if (id.equals(f.requester)) continue;
            var duty = plan.assignments().get(id.toString());
            if (duty == null || duty.duty() != Duty.SUPPRESS && duty.duty() != Duty.AIMED_FIRE
                    || !duty.sector().equals(sector) || !entry.getValue().covers(duty, plan.issuedAt(), f.now, remaining)) continue;
            suppressing |= duty.duty() == Duty.SUPPRESS;
            result.add(id);
        }
        return suppressing && result.size() >= plan.minimumFire() ? result : Set.of();
    }
}
