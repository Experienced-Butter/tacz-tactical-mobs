package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.team.TeamPhasePlan;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;

/** One private watch gun per hold deadline. Never grants an assignment or a support receipt. */
final class OverwatchOpportunity {
    private static final int PERIPHERAL_RANGE = 12;
    private long until = -1;
    private UUID owner;
    private int rounds;
    private UUID aiming;
    private long aimTick = -1, aimPlan = -1;

    boolean available(TeamPhasePlan plan, UUID member, Role role, long now) {
        return role == Role.RIFLEMAN && closeAvailable(plan, member, role, now);
    }

    boolean closeAvailable(TeamPhasePlan plan, UUID member, Role role, long now) {
        if ((role != Role.RIFLEMAN && role != Role.MACHINE_GUNNER)
                || plan == null || plan.phase() != TeamPhasePlan.Phase.HOLD_FIRE
                || now - plan.issuedAt() < 6 || now - plan.issuedAt() >= plan.leaseTicks()) return false;
        var assignment = plan.assignments().get(member.toString());
        // Never divert an active gun: even a private burst changes its cooldown and may relocate it.
        if (assignment == null || assignment.profile() != TeamPhasePlan.Profile.STATIONARY
                || assignment.duty() != OVERWATCH || assignment.minimumRounds() != 0) return false;
        int guns = 0;
        for (var a : plan.assignments().values()) {
            if (a.duty() != AIMED_FIRE && a.duty() != SUPPRESS && a.duty() != OVERWATCH) return false;
            if (a.activeFire()) guns++;
        }
        // Structural veto only. The director separately requires live lanes AND formal shot receipts.
        if (guns < plan.minimumFire() || plan.minimumFire() < 1) return false;
        if (aimPlan == plan.issuedAt() && now - aimTick <= 1 && !member.equals(aiming)) return false;
        // A hold reissue preserves its deadline: do not renew the owner or its burst budget.
        return until != plan.issuedAt() + plan.leaseTicks() || member.equals(owner) && rounds < 3;
    }

    /** A raised sight is a heartbeat, not ownership. Failure/loss cannot lock the whole lease. */
    void aiming(TeamPhasePlan plan, UUID member, long now) {
        aimPlan = plan.issuedAt();
        aimTick = now;
        aiming = member;
    }

    static boolean usable(Role role, WeaponCategory category, int loaded, int capacity) {
        return (role == Role.RIFLEMAN && category == WeaponCategory.MID
                || role == Role.MACHINE_GUNNER && category == WeaponCategory.MACHINE_GUN)
                && spare(loaded, capacity);
    }

    boolean claim(TeamPhasePlan plan, UUID member) {
        long deadline = plan.issuedAt() + plan.leaseTicks();
        if (deadline == until) return false;
        until = deadline;
        owner = member;
        rounds = 0;
        return true;
    }

    void fired(boolean last) { rounds = last ? 3 : rounds + 1; }

    static boolean spare(int loaded, int capacity) {
        return capacity > 0 && loaded > 6 && 3L * (loaded - 1) >= capacity;
    }

    /** Only after visible() succeeds. Extend the old cone to the sides, never behind the head.
     * Check horizontal facing separately so looking up/down cannot expose the rear hemisphere. */
    static boolean peripheral(long watch, Vec3 look, Vec3 delta, double distanceSquared) {
        return watch >= 0 && distanceSquared > 0 && distanceSquared <= PERIPHERAL_RANGE * PERIPHERAL_RANGE
                && look.horizontalDistanceSqr() > 1.e-6 && delta.horizontalDistanceSqr() > 1.e-6
                && look.x * delta.x + look.z * delta.z >= 0 && look.dot(delta) >= 0;
    }

    private static boolean peripheralSample(ThreatPriority.Contact c) {
        return c.sight().peripheral() || c.earlier() != null && c.earlier().peripheral();
    }

    /** A distant fallback never inherits the exit radius of a previously admitted close threat. */
    static UUID close(long now, double range, ThreatPriority.Sample focus, UUID closeHeld, long since,
                      List<ThreatPriority.Contact> contacts) {
        if (focus == null || !focus.fresh(now)) return null;
        var verified = contacts.stream().filter(c -> c.eligible(now, range)
                // Once turned, a continuous normal sight uses the usual exit hysteresis. A past
                // side sample must not qualify a *new* distant contact or extend side vision.
                && (!peripheralSample(c) || focus.distance() > PERIPHERAL_RANGE && c.sight().distance() <= PERIPHERAL_RANGE
                    || !c.sight().peripheral() && c.id().equals(closeHeld) && since >= 0 && since <= now)
                && (c.id().equals(closeHeld) || c.confirmed(now) && c.earlier().distance() <= range)).toList();
        return ThreatPriority.choose(now, range, focus, closeHeld, since, verified);
    }

    /** Unlike close self-defence, the primary is already outside the weapon envelope. Require two
     * personal sightings even at point blank, then keep that contact while the current lane is real. */
    static UUID choose(long now, double range, UUID held, List<ThreatPriority.Contact> contacts) {
        UUID best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (var c : contacts) {
            if (c.id() == null || !c.clear() || c.sight() == null || !c.sight().fresh(now)
                    || c.sight().tick() != now || !(c.sight().distance() <= range) || peripheralSample(c)) continue;
            if (c.id().equals(held)) return held;
            if (!c.confirmed(now) || c.earlier().distance() > range) continue;
            double d = c.sight().distance();
            if (d < nearest || d == nearest && c.id().compareTo(best) < 0) {
                best = c.id();
                nearest = d;
            }
        }
        return best;
    }
}
