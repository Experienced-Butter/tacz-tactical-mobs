package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.terrain.TerrainMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Per-member, transient correction at a proposed stop, never an independent tactical order. */
final class CoverFront {
    private Vec3 returning, rejected;
    private long until, retry, nextLog;
    private long sampled = -1;
    private Point position, direction;
    private List<Foot> hides = List.of();

    boolean returning(TerrainWalker walker) { return walker.owns(returning); }

    static Point point(Vec3 v) { return new Point(v.x, v.y, v.z); }

    static Point eye(Encounter e, Encounter.Member m, long now) {
        if (e.withdrawing() || e.waiting() || e.paused() || m.wounded.active()) return null;
        if (m.sight != null && m.sightAt >= 0 && m.sightAt <= now && now - m.sightAt <= 10) return point(m.sight);
        var observed = e.cover.defensiveEye(now);
        if (observed != null) return observed;
        // Motion caution only, including the first 40 ticks of stale-contact search. No clue, roster or spawn point.
        return e.lastSeen != null && e.seenAt >= 0 && e.seenAt <= now && now - e.seenAt <= 120
                ? point(e.lastSeen.add(0, 1.62, 0)) : null;
    }

    static CoverField field(ServerLevel level, Encounter e) {
        return new CoverField(level, e.arena ? SquadManager.get(level).arena.terrain() : null);
    }

    static boolean station(CoverField field, Vec3 from, Vec3 goal, Vec3 report) {
        return CoverSide.station(field, point(from), point(goal), point(report));
    }

    static boolean protectedAt(CoverField field, Vec3 goal, Vec3 report) {
        return CoverSide.protectedAt(field, point(goal), point(report));
    }

    boolean exposed(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        Point eye = eye(e, m, now);
        if (eye == null) return false;
        var here = point(p.position());
        if (now != sampled || !eye.equals(direction) || !here.equals(position)) {
            sampled = now;
            direction = eye;
            position = here;
            hides = CoverSide.behind(field(level, e), here, eye);
        }
        return !hides.isEmpty();
    }

    private void trace(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String why, Vec3 goal) {
        if (now < nextLog) return;
        nextLog = now + 40;
        TacticalTrace.log(level, e, m, "COVER_FRONT_HOLD", "reason", why, "pos", p.position(), "goal", goal);
    }

    boolean permitSearch(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, Vec3 goal, Point eye) {
        if (eye == null) return true;
        var field = field(level, e);
        if (CoverSide.station(field, point(p.position()), point(goal), eye)
                && (CoverSide.protectedAt(field, point(goal), eye) || !exposed(level, e, m, p, now))) return true;
        trace(level, e, m, p, now, "search_endpoint", goal);
        return false;
    }

    static boolean available(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                     TerrainMap map, CoverField field, Foot f, long now) {
        int x = p.getBlockX() - map.originX(), z = p.getBlockZ() - map.originZ();
        return map.ground(x, z) && field.walkable(f) && map.dryConnected(map.index(x, z), field.index(f))
                && HazardSensor.cool(level, new BlockPos(f.x(), f.y(), f.z()))
                && SquadManager.get(level).occupancy.free(e.id, m.id, null, f, now)
                && level.noCollision(p, p.getBoundingBox().move(CoverField.center(f).subtract(p.position())));
    }

    /** Called only in place of a stationary fallback, after urgent tasks and actual manoeuvres. */
    boolean recover(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!e.arena || m.peek != null || m.reloadStarted >= 0 || !TeamPhaseDirector.fit(p)
                || now < e.threatUntil || !HazardSensor.cool(level, p.blockPosition())) return false;
        var eye = eye(e, m, now);
        var map = SquadManager.get(level).arena.terrain();
        if (eye == null || map == null || Math.hypot(eye.x() - p.getX(), eye.z() - p.getZ()) < 8) return false;
        boolean active = m.terrain.owns(returning);
        if (!active && !exposed(level, e, m, p, now)) return false;
        var field = new CoverField(level, map);
        if (active) {
            var b = BlockPos.containing(returning);
            if (CoverSide.protectedAt(field, point(p.position()), eye)) {
                GunnerBrain.stop(m, p);
                return false;
            }
            if (now >= until || m.terrain.stalledStation(returning) || !CoverSide.protectedAt(field, point(returning), eye)
                    || !available(level, e, m, p, map, field, new Foot(b.getX(), b.getY(), b.getZ()), now)) {
                rejected = returning;
                returning = null;
                GunnerBrain.stop(m, p);
                if (!exposed(level, e, m, p, now)) return false;
                active = false;
            }
        }
        if (!active) {
            if (now < retry) return false;
            var report = new Vec3(eye.x(), eye.y(), eye.z());
            var goal = CoverSide.refuge(field, hides, eye,
                    f -> !CoverField.center(f).equals(rejected)
                            && e.breaker.permitsRefuge(e, m, report, CoverField.center(f), now)
                            && available(level, e, m, p, map, field, f, now), f -> {
                        var muzzle = CoverField.center(f).add(0, p.getEyeHeight(), 0);
                        return muzzle.distanceTo(report) <= FireControl.range(m.role, e.environment)
                                && Perception.loadedBetween(level, muzzle, report) && FireControl.laneFrom(level, e, p, muzzle, report);
                    });
            rejected = null;
            retry = now + 8;
            if (goal == null) return false;
            returning = CoverField.center(goal);
            until = now + 80;
            trace(level, e, m, p, now, "return", returning);
        }
        TeamPhaseDirector.lower(m, p);
        OpenProne.release(p);
        return m.terrain.toStation(level, e, m, p, returning, MovementState.RUN);
    }
}
