package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import com.example.tacztactical.core.MovementState;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** One supplemental lane per squad. No world, enemy handles, movement orders or formal shot credit. */
final class CoveringFire {
    static final int FRESH = 20;

    record Gun(UUID id, Role role, WeaponCategory category, int loaded, int capacity,
               boolean free, boolean stationary, boolean fit, boolean ready, boolean reloading) {
        boolean usable() {
            return id != null && free && fit && ready && !reloading
                    && loaded <= (long) capacity + 1 && OverwatchOpportunity.usable(role, category, loaded, capacity);
        }
        boolean eligible() { return stationary && usable(); }
    }

    record Report(UUID focus, Vec3 point, long seenAt) {
        boolean fresh(UUID current, long now) {
            return focus != null && focus.equals(current) && point != null && seenAt >= 0
                    && seenAt <= now && now - seenAt <= FRESH;
        }
    }

    record Offer(UUID shooter, UUID mover, Report report, long tick, int directRange, UUID anchor, int loaded) {
        String intent() { return "SUPPRESSIVE"; }
        boolean walking() { return anchor != null; }
        String source() { return walking() ? "WALKING_FIRE" : "COVERING_FIRE"; }
    }

    // Only a live, owned WALK path with measured forward progress can use the moving half of the lane.
    record Stride(MovementState gait, boolean sprint, boolean navigating, Vec3 from, Vec3 feet) {
        boolean advancingTo(Vec3 point) {
            return gait == MovementState.WALK && !sprint && navigating && advancing(from, feet, point);
        }
    }

    // Demand comes from actual progress toward the SAME fixed report, never from the target moving
    // toward an idle line, gait intent, a stalled route, a lateral shuffle or initial retreat.
    static boolean advancing(Vec3 previous, Vec3 feet, Vec3 report) {
        if (previous == null || feet == null || report == null) return false;
        double step = feet.subtract(previous).horizontalDistance();
        return step >= .04 && step <= 1.5 && previous.subtract(report).horizontalDistance()
                - feet.subtract(report).horizontalDistance() >= Math.max(.03, step * .35);
    }

    static boolean envelope(Role role, int directRange, double distance) {
        if (role != Role.MACHINE_GUNNER && role != Role.RIFLEMAN) return false;
        int extension = role == Role.MACHINE_GUNNER ? 20 : 18;
        return directRange > 0 && distance > directRange && distance <= Math.min(70, directRange + extension);
    }

    private long next;
    private UUID previous;
    private int rounds;

    // Member ticks are serial. The first eligible, clear gun takes this opportunity; give another
    // gun first refusal on the next one. The extra wait applies only to cover, not to named fire.
    boolean due(UUID shooter, long now) {
        return shooter != null && now >= next && (!shooter.equals(previous) || now - next >= 3);
    }

    Offer offer(Gun gun, Vec3 eye, int directRange, UUID focus, Report report, long now,
                Supplier<UUID> advancingAlly, Predicate<Vec3> clear) {
        if (gun == null || !gun.eligible() || !due(gun.id, now) || eye == null || report == null
                || !report.fresh(focus, now) || !envelope(gun.role, directRange, eye.distanceTo(report.point))) return null;
        var mover = advancingAlly.get();
        if (mover == null || mover.equals(gun.id) || !clear.test(report.point)) return null;
        return new Offer(gun.id, mover, report, now, directRange, null, gun.loaded);
    }

    Offer walking(Gun gun, Stride step, Vec3 eye, int range, UUID focus, Report report, long now,
                  Supplier<UUID> stationaryAlly, Predicate<Vec3> clear) {
        if (gun == null || gun.stationary || !gun.usable() || !due(gun.id, now) || eye == null
                || report == null || !report.fresh(focus, now) || !step.advancingTo(report.point)
                || !envelope(gun.role, range, eye.distanceTo(report.point)) || !clear.test(report.point)) return null;
        var anchor = stationaryAlly.get();
        if (anchor == null || anchor.equals(gun.id)) return null;
        return new Offer(gun.id, gun.id, report, now, range, anchor, gun.loaded);
    }

    /** Only the physical shot outcome consumes the squad budget. Never reset on a focus change. */
    boolean record(Offer offer, FireControl.Outcome outcome) {
        if (offer == null || !due(offer.shooter, offer.tick)
                || outcome != FireControl.Outcome.SHOT && outcome != FireControl.Outcome.LAST_SHOT) return false;
        previous = offer.shooter;
        if (++rounds == 3) {
            rounds = 0;
            next = offer.tick + 16;
        } else next = offer.tick + 5;
        return true;
    }
}
