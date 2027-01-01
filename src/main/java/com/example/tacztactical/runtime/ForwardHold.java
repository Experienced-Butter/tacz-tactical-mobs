package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.ShortRangePolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.function.Predicate;

/** Per independent short gun. No team task, target, support receipt or navigation ownership of its own. */
final class ForwardHold {
    static final int ACQUIRE_RADIUS = 12;
    private UUID focus;
    private Vec3 station;
    private long started, arrived = -1, nextSurvey, crossedAt = -1;

    record Risk(boolean crossed, boolean open, boolean hurt, boolean low, boolean support, boolean buddy) {
        // A gun with a lane in the rear is not a replacement at this wall. Give it time
        // to bound. Only a renewed hit/crossfire can extend the old danger veto.
        boolean consolidate(long settled, int slot) {
            if (waitForCover(settled, slot)) return true;
            if (!open && !crossed && !hurt && !low) return false;
            if (support && buddy && !low) return settled < 20;
            return settled < (support ? 40 : 64) + Math.floorMod(slot, 4) * 4;
        }

        boolean waitForCover(long settled, int slot) {
            // Renew danger only from a real hit or a fresh pair of diverging sight lines. A stale
            // support gap or a permanent health deficit cannot keep both sides here indefinitely.
            if (hurt || crossed && !(support && buddy && !low && settled >= 20)) return true;
            if (low && settled < 56) return true;
            return open && !support && settled < (buddy ? 32 : 48) + Math.floorMod(slot, 4) * 4;
        }
    }

    static boolean forward(Vec3 anchor, Vec3 feet, ShortRangeCombat.Contact contact, long now, double outer) {
        if (contact == null || !contact.current(now)) return false;
        var axis = contact.point().subtract(feet);
        double distance = axis.horizontalDistance();
        var travel = feet.subtract(anchor);
        return distance > outer && (travel.x * axis.x + travel.z * axis.z) >= 8 * distance;
    }

    /** Two distinct, personally seen enemies ahead, not two updates of the same contact. */
    static boolean separated(Vec3 origin, Vec3 first, Vec3 second) {
        var a = first.subtract(origin);
        var b = second.subtract(origin);
        double dot = a.x * b.x + a.z * b.z;
        return dot > 0 && dot < .975 * a.horizontalDistance() * b.horizontalDistance();
    }

    private static boolean crossing(ServerLevel level, Encounter e, Pillager p, Vec3 point) {
        if (e.playerMode() || e.rival == null) return false;
        var eye = p.getEyePosition();
        var look = p.getViewVector(1F);
        Vec3 first = null;
        for (var candidate : CombatTarget.candidates(level, e)) {
            if (!Perception.visible(level, e, p, candidate, Perception.ARENA_SIGHT_RANGE)
                    || !Perception.inView(look, candidate.getEyePosition().subtract(eye))) continue;
            var seen = candidate.getEyePosition();
            if (seen.subtract(eye).dot(point.subtract(eye)) <= 0) continue;
            if (first == null) first = seen;
            else if (separated(eye, first, seen)) return true;
        }
        return false;
    }

    private static boolean accompanied(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 point) {
        for (var ally : e.members.values()) {
            if (ally == m || ally.wounded.active() || ally.reloadStarted >= 0) continue;
            var actor = SquadManager.loaded(level, e, ally.id);
            if (actor != null && actor.isAlive() && !actor.isNoAi() && TeamPhaseDirector.fit(actor)
                    && actor.distanceToSqr(p) <= 64 && actor.position().distanceTo(point) <= p.position().distanceTo(point) + 4)
                return true;
        }
        return false;
    }

    static boolean bounded(Vec3 node, Vec3 station, Vec3 point) {
        var axis = point.subtract(station);
        var delta = node.subtract(station);
        return delta.x * axis.x + delta.z * axis.z <= .45 * axis.horizontalDistance();
    }

    boolean claims(Vec3 goal, long now) {
        return station != null && now <= nextSurvey && station.distanceToSqr(goal) < 1;
    }

    // Publish only the occupied, protected footprint; never advertise an approach as fire support.
    Vec3 pivot(long now, UUID target, CoverField field, Vec3 feet, Vec3 point) {
        return station != null && arrived >= 0 && now >= arrived && now <= nextSurvey && focus.equals(target)
                && atPost(field, feet, station, point) ? station : null;
    }

    void clear() {
        station = null;
        arrived = crossedAt = -1;
    }

    void failed(long now) {
        clear();
        nextSurvey = now + 8;
    }

    /** Null leaves the normal approach untouched. While deployed, recheck actual protection every tick. */
    Vec3 choose(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                ShortRangeCombat.Contact report, double outer, double areaRange, Predicate<Vec3> support,
                Predicate<Vec3> free) {
        var here = p.position();
        if (!e.arena || e.target == null || now < e.threatUntil || !forward(e.anchor, here, report, now, outer)) {
            clear();
            return null;
        }
        if (!e.target.equals(focus)) {
            // A new visible rival on the same side does not erase physical possession.
            // The geometry, occupancy and approach path below are checked against the new ray.
            crossedAt = -1;
            focus = e.target;
            if (station != null) nextSurvey = now;
        }
        if (station == null && now < nextSurvey) return null;
        var map = SquadManager.get(level).arena.terrain();
        var point = report.point();
        var field = CoverFront.field(level, e);
        if (map == null || !HazardSensor.cool(level, p.blockPosition())) {
            clear();
            return null;
        }
        if (station != null) {
            double reach = here.distanceTo(station);
            long budget = 80 + 14L * (long) Math.ceil(reach);
            if (!CoverFront.protectedAt(field, station, point) || reach > ACQUIRE_RADIUS + 1
                    || arrived < 0 && now - started > budget) {
                failed(now);
                return null;
            }
            if (arrived >= 0 && !atPost(field, here, station, point)) {
                arrived = -1;
                started = now;
            }
            if (arrived < 0 && atPost(field, here, station, point)) {
                arrived = now;
                TacticalTrace.log(level, e, m, "FORWARD_HOLD", "pos", here, "goal", station,
                        "report", point, "age", now - report.seenAt(), "distance", p.getEyePosition().distanceTo(point),
                        "lane", FireControl.lane(level, e, p, point));
            }
            if (now < nextSurvey) return station;
        }
        nextSurvey = now + 4;
        Predicate<Foot> available = f -> free.test(CoverField.center(f))
                && CoverFront.available(level, e, m, p, map, field, f, now);
        if (station == null) {
            var foot = CoverSide.foothold(field, CoverFront.point(here), CoverFront.point(point), available, f -> {
                var muzzle = CoverField.center(f).add(0, p.getEyeHeight(), 0);
                return muzzle.distanceTo(point) <= areaRange && Perception.loadedBetween(level, muzzle, point)
                        && FireControl.laneFrom(level, e, p, muzzle, point);
            }, ACQUIRE_RADIUS);
            if (foot == null) return null;
            station = CoverField.center(foot);
            started = now;
        } else {
            var b = BlockPos.containing(station);
            if (!available.test(new Foot(b.getX(), b.getY(), b.getZ()))) {
                failed(now);
                return null;
            }
        }
        if (crossing(level, e, p, point)) crossedAt = now;
        var next = ShortRangeCombat.waypoint(station, point, outer, m.slot);
        boolean open = next.subtract(station).horizontalDistanceSqr() >= 4 && !CoverFront.protectedAt(field, next, point);
        var risk = new Risk(ShortRangePolicy.fresh(now, crossedAt, 20), open, now < m.hurtUntil,
                SquadTactics.health(p) <= .5, support.test(station), accompanied(level, e, m, p, point));
        long settled = arrived < 0 ? 0 : now - arrived;
        if (!risk.consolidate(settled, m.slot)) {
            if (now > started) {
                TacticalTrace.log(level, e, m, "ADVANCE_RESUME", "pos", here, "goal", station,
                        "settled", settled, "risk", risk);
                nextSurvey = now + 20;
            }
            clear();
        } else if (now == started) {
            TacticalTrace.log(level, e, m, "FORWARD_APPROACH", "pos", here, "goal", station,
                    "report", point, "age", now - report.seenAt(), "risk", risk);
        }
        return station;
    }

    static boolean atPost(CoverField field, Vec3 here, Vec3 goal, Vec3 point) {
        return BlockPos.containing(here).equals(BlockPos.containing(goal)) && CoverFront.protectedAt(field, here, point);
    }
}
