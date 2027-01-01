package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Field;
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
    // Normal bound. A recovery scout may survey one extra walking leg, not sprint it.
    static final int BOUND_RADIUS = 28;
    private static final int SURVEY_RADIUS = BOUND_RADIUS + 8;
    private boolean advancing, opening;
    private UUID focus;
    private Vec3 station, occupied;
    private Risk sampled;
    private long approachUntil, arrived = -1, nextSurvey, crossedAt = -1;
    private long leaseUntil, brakeUntil, invalidSince = -1, blockedSince = -1;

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

    static boolean crossing(ServerLevel level, Encounter e, Pillager p, Vec3 point) {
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

    static boolean accompanied(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 point) {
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

    boolean assigned(long now) {
        return station != null && now <= leaseUntil || now < brakeUntil;
    }

    boolean claims(Vec3 goal, long now) {
        return station != null && assigned(now) && (station.distanceToSqr(goal) < 1
                || occupied != null && BlockPos.containing(occupied).equals(BlockPos.containing(goal)));
    }

    // Publish only the occupied, protected footprint; never advertise an approach as fire support.
    Vec3 pivot(long now, UUID target, com.example.tacztactical.core.cover.CoverTactics.Field field,
               Vec3 feet, Vec3 point) {
        return occupied != null && invalidSince < 0 && now >= arrived && now <= nextSurvey && focus.equals(target)
                && BlockPos.containing(occupied).equals(BlockPos.containing(feet))
                && atPost(field, feet, station, point) ? feet : null;
    }

    void clear() {
        station = occupied = null;
        advancing = opening = false;
        sampled = null;
        arrived = crossedAt = invalidSince = blockedSince = -1;
    }

    /** Only an already authorised advance can start a bound. A cooldown is not a movement grant. */
    Vec3 begin(Field field, UUID target, Vec3 here, ShortRangeCombat.Contact report, long now,
               double outer, double speed, Predicate<Foot> available, Predicate<Foot> lane) {
        return acquire(field, target, here, report, now, outer, speed, available, lane, BOUND_RADIUS);
    }

    /** Movement-only recovery: keep the real protected destination throughout both gaits. */
    Vec3 beginOpening(Field field, UUID target, Vec3 here, ShortRangeCombat.Contact report, long now,
                     double outer, double speed, Predicate<Foot> available, Predicate<Foot> lane) {
        if (report == null || !report.primary()) return null;
        var goal = acquire(field, target, here, report, now, outer, speed, available, lane, SURVEY_RADIUS);
        if (goal != null) opening = true;
        return goal;
    }

    private Vec3 acquire(Field field, UUID target, Vec3 here, ShortRangeCombat.Contact report, long now,
                         double outer, double speed, Predicate<Foot> available, Predicate<Foot> lane, int radius) {
        if (target == null || report == null || !report.current(now) || assigned(now)) return null;
        clear();
        var point = report.point();
        var foot = CoverSide.nextStrongpoint(field, CoverFront.point(here), CoverFront.point(point), f -> {
            var goal = CoverField.center(f);
            // Do not buy a good endpoint with an inevitable stop in open ground at the band edge.
            return goal.subtract(point).horizontalDistance() > outer && ShortRangeCombat.safe(here, report, goal, speed, now)
                    && available.test(f);
        }, lane, radius);
        if (foot == null) return null;
        return claim(target, here, CoverField.center(foot), now);
    }

    Vec3 beginSlope(Field field, java.util.List<HillBound.Step> steps, UUID target, Vec3 here, ShortRangeCombat.Contact report, long now,
                    double outer, double speed, Predicate<Foot> available, boolean scout) {
        if (assigned(now) || target == null || report == null || !report.primary() || !report.visual()
                || !report.current(now) || now - report.seenAt() > 12) return null;
        var goal = HillBound.find(field, steps, here, report.point(), available,
                g -> g.subtract(report.point()).horizontalDistance() > outer
                        && ShortRangeCombat.safe(here, report, g, speed, now) ? g : null);
        if (goal == null) return null;
        clear();
        opening = scout;
        return claim(target, here, goal, now);
    }

    private Vec3 claim(UUID target, Vec3 here, Vec3 goal, long now) {
        focus = target;
        advancing = true;
        station = goal;
        nextSurvey = now; // sample real danger before the first possible arrival
        leaseUntil = now + 8;
        approachUntil = now + 80 + 14L * (long) Math.ceil(here.distanceTo(station));
        return station;
    }

    MovementState gait(Vec3 here) {
        // Keep a two-block margin for the wall behind a shoulder. First step and
        // converging hostile sight lines never authorise a recovery sprint.
        if (opening && (sampled == null || sampled.crossed() || sampled.low()
                || here.distanceTo(station) > BOUND_RADIUS - 2)) return MovementState.WALK;
        return advancing && station != null && !parked() && here.distanceToSqr(station) > 9
                ? MovementState.RUN : MovementState.WALK;
    }

    static boolean available(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                             CoverField field, Foot f, long now) {
        if (e.arena) {
            var map = SquadManager.get(level).arena.terrain();
            return map != null && CoverFront.available(level, e, m, p, map, field, f, now);
        }
        return field.walkable(f) && HazardSensor.cool(level, new BlockPos(f.x(), f.y(), f.z()))
                && SquadManager.get(level).occupancy.free(e.id, m.id, null, f, now)
                && level.noCollision(p, p.getBoundingBox().move(CoverField.center(f).subtract(p.position())));
    }

    static boolean lane(ServerLevel level, Encounter e, Pillager p, Foot f, Vec3 point, double range) {
        var muzzle = CoverField.center(f).add(0, p.getEyeHeight(), 0);
        return muzzle.distanceTo(point) <= range && Perception.loadedBetween(level, muzzle, point)
                && FireControl.laneFrom(level, e, p, muzzle, point);
    }

    void failed(long now) {
        clear();
        brakeUntil = nextSurvey = now + 8;
    }

    // A rejected navigation sample is not proof that the wall disappeared. Stop before retrying.
    void route(long now, boolean accepted) {
        if (accepted) blockedSince = -1;
        else if (blockedSince < 0) blockedSince = now;
        else if (now - blockedSince >= 12) failed(now);
    }

    /** Null while assigned means brake, not permission to fall through to ADVANCE. */
    Vec3 choose(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                ShortRangeCombat.Contact report, double outer, double areaRange, Predicate<Vec3> support,
                Predicate<Vec3> free) {
        var here = p.position();
        if ((!e.arena && !advancing) || e.target == null || report == null || !report.current(now)) {
            clear();
            return null;
        }
        if (station == null && (now < nextSurvey || now < e.threatUntil || !forward(e.anchor, here, report, now, outer)))
            return null;
        var point = report.point();
        var field = CoverFront.field(level, e);
        if ((e.arena && SquadManager.get(level).arena.terrain() == null) || !HazardSensor.cool(level, p.blockPosition())) {
            if (station != null) failed(now);
            return null;
        }
        Predicate<Foot> available = f -> free.test(CoverField.center(f))
                && available(level, e, m, p, field, f, now);
        boolean selecting = station == null;
        long previousArrival = arrived;
        var goal = update(field, e.target, here, report, now, e.threatUntil, m.slot, available,
                f -> lane(level, e, p, f, point, areaRange), base -> {
            if (crossing(level, e, p, point)) crossedAt = now;
            var next = ShortRangeCombat.waypoint(base, point, outer, m.slot);
            boolean open = next.subtract(base).horizontalDistanceSqr() >= 4 && !CoverFront.protectedAt(field, next, point);
            return new Risk(ShortRangePolicy.fresh(now, crossedAt, 20), open, now < m.hurtUntil,
                    SquadTactics.health(p) <= .5, support.test(base), accompanied(level, e, m, p, point));
        });
        if (selecting && goal != null) TacticalTrace.log(level, e, m, "FORWARD_APPROACH", "pos", here,
                "goal", goal, "report", point, "age", now - report.seenAt(), "risk", sampled);
        if (previousArrival < 0 && arrived >= 0) TacticalTrace.log(level, e, m, "FORWARD_HOLD", "pos", here,
                "goal", station, "pivot", occupied, "report", point, "age", now - report.seenAt(),
                "distance", p.getEyePosition().distanceTo(point), "lane", FireControl.lane(level, e, p, point));
        if (!selecting && station == null) TacticalTrace.log(level, e, m,
                nextSurvey > brakeUntil ? "ADVANCE_RESUME" : "FORWARD_BRAKE", "pos", here,
                "settled", previousArrival < 0 ? 0 : now - previousArrival, "risk", sampled, "brakeUntil", brakeUntil);
        return goal;
    }

    /** Same transition for local and ordered movement. Only the initial survey needs a danger trigger. */
    Vec3 update(com.example.tacztactical.core.cover.CoverTactics.Field field, UUID target, Vec3 here,
                ShortRangeCombat.Contact report, long now, long threatUntil, int slot, Predicate<Foot> available,
                Predicate<Foot> lane, java.util.function.Function<Vec3, Risk> risk) {
        if (target == null || report == null || !report.current(now) || advancing && !target.equals(focus)) {
            if (advancing) failed(now);
            return null;
        }
        if (station != null && now > leaseUntil) clear();
        var point = report.point();
        boolean selecting = station == null;
        if (selecting && (now < nextSurvey || now < threatUntil)) return null;
        if (!target.equals(focus)) {
            focus = target;
            crossedAt = -1;
            nextSurvey = now;
        }
        boolean survey = now >= nextSurvey;
        if (survey) nextSurvey = now + 4;
        if (selecting) {
            var foot = CoverSide.foothold(field, CoverFront.point(here), CoverFront.point(point), available, lane, ACQUIRE_RADIUS);
            if (foot == null) return null;
            station = CoverField.center(foot);
            sampled = risk.apply(station);
            if (!sampled.consolidate(0, slot)) { clear(); return null; }
            approachUntil = now + 80 + 14L * (long) Math.ceil(here.distanceTo(station));
        }
        leaseUntil = now + 8;
        int limit = opening ? SURVEY_RADIUS : advancing ? BOUND_RADIUS : ACQUIRE_RADIUS;
        if (here.distanceTo(station) > limit + 1 || arrived < 0 && now > approachUntil
                || opening && arrived < 0 && now < threatUntil) {
            failed(now);
            return null;
        }
        // Never move or publish through a bad ray. A momentary obstruction may recover in place.
        if (!CoverSide.protectedAt(field, CoverFront.point(station), CoverFront.point(point))
                || (advancing || survey || invalidSince >= 0) && !available.test(foot(station))) {
            if (invalidSince < 0) invalidSince = now;
            else if (now - invalidSince >= 8) failed(now);
            return null;
        }
        invalidSince = -1;
        boolean parked = atPost(field, here, station, point) && available.test(foot(here));
        if (parked) {
            if (arrived < 0) arrived = now;
            occupied = here;
            blockedSince = -1;
        } else if (arrived >= 0) {
            occupied = null;
            arrived = -1;
            approachUntil = now + 80;
        }
        if (survey && !selecting) sampled = risk.apply(parked ? here : station);
        if (opening && !parked && sampled.hurt()) {
            failed(now);
            return null;
        }
        if (parked && !retain(sampled, now - arrived, slot)) {
            failed(now);
            nextSurvey = now + 20; // finite brake, then hand back before another survey
            return null;
        }
        return station;
    }

    boolean parked() { return occupied != null && invalidSince < 0; }

    static boolean retain(Risk risk, long settled, int slot) {
        int minimum = risk.support() ? 20 : 64 + Math.floorMod(slot, 4) * 4;
        return settled < minimum || settled < 120 && risk.consolidate(settled, slot);
    }

    private static Foot foot(Vec3 pos) {
        var b = BlockPos.containing(pos);
        return new Foot(b.getX(), b.getY(), b.getZ());
    }

    static boolean atPost(com.example.tacztactical.core.cover.CoverTactics.Field field, Vec3 here, Vec3 goal, Vec3 point) {
        if (point == null || Math.abs(here.y - goal.y) > .25 || here.distanceToSqr(goal) > 1.25 * 1.25
                || !bounded(here, goal, point)) return false;
        var a = foot(here);
        var b = foot(goal);
        return a.y() == b.y() && Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z()) <= 1
                && field.walkable(a) && field.walkable(b)
                && CoverSide.protectedAt(field, CoverFront.point(goal), CoverFront.point(point))
                && CoverSide.protectedAt(field, CoverFront.point(here), CoverFront.point(point));
    }
}
