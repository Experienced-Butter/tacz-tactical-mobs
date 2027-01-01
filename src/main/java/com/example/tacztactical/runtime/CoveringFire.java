package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import net.minecraft.world.phys.Vec3;

import com.example.tacztactical.core.MovementState;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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

    record Offer(UUID shooter, UUID mover, Report report, long tick, int directRange, UUID anchor, int loaded,
                 UUID command, Report origin) {
        Offer(UUID shooter, UUID mover, Report report, long tick, int directRange, UUID anchor, int loaded) {
            this(shooter, mover, report, tick, directRange, anchor, loaded, report.focus, null);
        }
        String intent() { return "SUPPRESSIVE"; }
        boolean walking() { return anchor != null; }
        String source() { return origin != null ? "COUNTER_TRANSFER" : walking() ? "WALKING_FIRE" : "COVERING_FIRE"; }
        boolean current(UUID focus, long now) {
            return now == tick && command != null && command.equals(focus) && (origin == null
                    ? report.fresh(focus, now) : mover.equals(report.focus) && moving(origin, report, now));
        }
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

    // Only a live transfer owner can treat a cross-front leg as progress. Never infer a
    // transfer from a pose, a station reservation, a retreat or an enemy closing the gap.
    static boolean transferring(Stride stride, Vec3 point, boolean owned) {
        if (stride == null || !stride.navigating || stride.from == null || stride.feet == null || point == null
                || stride.gait != MovementState.WALK && stride.gait != MovementState.RUN) return false;
        if (advancing(stride.from, stride.feet, point)) return true;
        double step = stride.feet.subtract(stride.from).horizontalDistance();
        return owned && step >= .04 && step <= 1.5 && stride.feet.subtract(point).horizontalDistance()
                <= stride.from.subtract(point).horizontalDistance() + .15 * step;
    }

    static boolean moving(Report from, Report to, long now) {
        if (from == null || to == null || !to.fresh(from.focus, now) || !from.fresh(to.focus, now)
                || now - to.seenAt > 6) return false;
        long dt = to.seenAt - from.seenAt;
        double step = to.point.subtract(from.point).horizontalDistance();
        return dt > 0 && dt <= 12 && step >= .06 * dt && step <= 1.5 * dt;
    }

    // Keep the previous *distinct* visual tick, not the last time another gun read the report.
    private record Track(Report from, Report to) {}
    private final Map<UUID, Track> tracks = new LinkedHashMap<>();

    void observe(Report report, long now) {
        if (report == null || !report.fresh(report.focus, now)) return;
        tracks.values().removeIf(t -> !t.to.fresh(t.to.focus, now));
        var old = tracks.get(report.focus);
        if (old == null || old.to.seenAt < report.seenAt)
            tracks.put(report.focus, new Track(old == null ? null : old.to, report));
    }

    Report primary(UUID focus, Report team, long now) {
        var track = tracks.get(focus);
        if (track != null && track.to.fresh(focus, now) && now - track.to.seenAt <= 6
                && (team == null || !team.fresh(focus, now) || track.to.seenAt > team.seenAt)) return track.to;
        return team != null && team.fresh(focus, now) ? team : null;
    }

    // Only evaluated after the named shot failed. Do not use near-contact or increase the outer ceiling.
    static boolean stationaryRange(Role role, int range, double distance) {
        return envelope(role, range, distance) || (role == Role.MACHINE_GUNNER || role == Role.RIFLEMAN)
                && distance > 24 && distance <= range;
    }

    Offer counter(Gun gun, Vec3 eye, int range, UUID command, long now, Predicate<Vec3> clear) {
        if (gun == null || !gun.eligible() || !due(gun.id, now) || command == null || eye == null) return null;
        Track best = null;
        for (var t : tracks.values()) {
            if (!moving(t.from, t.to, now) || t.to.focus.equals(gun.id)
                    || best != null && best.to.seenAt >= t.to.seenAt
                    || !stationaryRange(gun.role, range, eye.distanceTo(t.to.point)) || !clear.test(t.to.point)) continue;
            best = t;
        }
        return best == null ? null : new Offer(gun.id, best.to.focus, best.to, now, range, null,
                gun.loaded, command, best.from);
    }

    static boolean envelope(Role role, int directRange, double distance) {
        if (role != Role.MACHINE_GUNNER && role != Role.RIFLEMAN) return false;
        int extension = role == Role.MACHINE_GUNNER ? 20 : 18;
        return directRange > 0 && distance > directRange && distance <= Math.min(70, directRange + extension);
    }

    private long next;
    private UUID previous;
    private UUID lastCovered;
    private long lastShot;
    private int rounds;

    boolean backing(UUID gun, UUID focus, long now) {
        return previous != null && previous.equals(gun) && lastCovered != null && lastCovered.equals(focus)
                && now >= lastShot && now - lastShot <= 16;
    }

    // Member ticks are serial. The first eligible, clear gun takes this opportunity; give another
    // gun first refusal on the next one. The extra wait applies only to cover, not to named fire.
    boolean due(UUID shooter, long now) {
        return shooter != null && now >= next && (!shooter.equals(previous) || now - next >= 3);
    }

    Offer offer(Gun gun, Vec3 eye, int directRange, UUID focus, Report report, long now,
                Supplier<UUID> advancingAlly, Predicate<Vec3> clear) {
        return offer(gun, eye, directRange, focus, report, now, advancingAlly, clear, false);
    }

    Offer offer(Gun gun, Vec3 eye, int directRange, UUID focus, Report report, long now,
                Supplier<UUID> advancingAlly, Predicate<Vec3> clear, boolean namedUnavailable) {
        if (gun == null || !gun.eligible() || !due(gun.id, now) || eye == null || report == null
                || !report.fresh(focus, now)) return null;
        double distance = eye.distanceTo(report.point);
        if (!(namedUnavailable ? stationaryRange(gun.role, directRange, distance)
                : envelope(gun.role, directRange, distance))) return null;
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
        lastCovered = offer.walking() ? null : offer.report.focus;
        lastShot = offer.tick;
        if (++rounds == 3) {
            rounds = 0;
            next = offer.tick + 16;
        } else next = offer.tick + 5;
        return true;
    }
}
