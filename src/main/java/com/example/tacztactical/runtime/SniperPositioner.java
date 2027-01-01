package com.example.tacztactical.runtime;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.strategy.EnvironmentTactics;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Per marksman; never consumes a maneuver slot, support receipt or captain's station. */
final class SniperPositioner {
    private CheckedWalk walk;
    private UUID focus;
    private Vec3 survey;
    private long nextSurvey, nextTrace;
    private boolean threatened;
    private static final int RADIUS = 7;
    private static final int MAX_PATH = 11;
    private record Option(BlockPos at, double score, int lanes, boolean shield) {}

    static double score(boolean shield, int lanes, double range, double preferred, double nearest,
                        double height, double lateral, double travel, boolean pressure) {
        // In the open accept only distant, broad lanes. When taking fire require a real escape.
        if (nearest < 10 || lanes == 0 || !shield && (pressure || nearest < 24 || lanes < 3))
            return Double.NEGATIVE_INFINITY;
        return (shield ? 60 : 0) + 10 * lanes + 3 * Math.clamp(height, -3, 4)
                + Math.min(6, lateral) - .6 * Math.abs(range - preferred) - 1.5 * travel;
    }

    static Vec3 report(Encounter e, long now) {
        if (e.target == null) return null;
        Point seen = e.cover.observed(e.target, now, (int) GunnerBrain.STALE_CONTACT_TICKS);
        if (seen != null) return new Vec3(seen.x(), seen.y(), seen.z());
        return e.lastSeen != null && e.seenAt >= 0 && now >= e.seenAt && now - e.seenAt <= GunnerBrain.STALE_CONTACT_TICKS
                ? e.lastSeen.add(0, 1.4, 0) : null;
    }

    // A firing square must have an unobstructed single step into a real, fully protected hide.
    private static boolean shield(ServerLevel level, Encounter e, Pillager p, CoverField field, BlockPos pos,
                                  List<Point> threats, long now) {
        for (var b : List.of(pos.north(), pos.south(), pos.east(), pos.west())) {
            if (!field.walkable(CheckedWalk.foot(b)) || !PeekController.protectedAt(field, Vec3.atBottomCenterOf(b),
                    CoverTactics.Stance.STANDING, threats)) continue;
            if (CheckedWalk.safe(level, e, p, field, b, now, 8)
                    && CoverTactics.assess(field, CheckedWalk.foot(b), threats).status() == CoverTactics.Status.SAFE) return true;
        }
        return false;
    }

    private static Option evaluate(ServerLevel level, Encounter e, Pillager p, CoverField field, BlockPos b,
                                   Vec3 report, List<Point> threats, long now, boolean pressure) {
        if (!CheckedWalk.safe(level, e, p, field, b, now, 10)) return null;
        var feet = Vec3.atBottomCenterOf(b);
        var eye = feet.add(0, p.getEyeHeight(), 0);
        var delta = report.subtract(eye);
        int limit = FireControl.range(Role.SNIPER, e.environment);
        if (delta.length() > limit || !FireControl.laneFrom(level, e, p, eye, report)) return null;
        var side = new Vec3(-delta.z, 0, delta.x).normalize();
        int lanes = 1;
        for (var point : List.of(report.add(side.scale(.24)), report.subtract(side.scale(.24)), report.add(0, -.6, 0)))
            if (eye.distanceTo(point) <= limit && FireControl.laneFrom(level, e, p, eye, point)) lanes++;
        double nearest = Double.POSITIVE_INFINITY;
        for (var t : threats) nearest = Math.min(nearest, CoverCoordinator.range(CheckedWalk.foot(b), t));
        boolean shield = shield(level, e, p, field, b, threats, now);
        var offset = feet.subtract(p.position());
        double value = score(shield, lanes, delta.length(), EnvironmentTactics.preferredRange(e.profile, Role.SNIPER, e.environment),
                nearest, -delta.y, Math.abs(offset.dot(side)), offset.length(), pressure);
        return Double.isFinite(value) ? new Option(b, value, lanes, shield) : null;
    }

    private void choose(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, Vec3 target,
                        boolean clear, boolean pressure) {
        var field = new CoverField(level, e.arena ? SquadManager.get(level).arena.terrain() : null);
        var threats = new ArrayList<>(e.cover.threats);
        threats.add(CoverCoordinator.point(target));
        var current = evaluate(level, e, p, field, p.blockPosition(), target, threats, now, pressure);
        // Even with a remembered report, don't oscillate between equivalent firing squares.
        double floor = current == null ? Double.NEGATIVE_INFINITY : current.score + (clear ? 8 : 0);
        var options = new ArrayList<Option>();
        // Dense near ring, alternating far grid. Limit expensive vanilla path probes per survey.
        for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            int r = x*x + z*z;
            if (r == 0 || r > RADIUS*RADIUS || r > 9 && ((x + z + now / 25) & 1) != 0) continue;
            var b = CheckedWalk.ground(level, e, p.getBlockX() + x, p.getBlockZ() + z);
            var option = evaluate(level, e, p, field, b, target, threats, now, pressure);
            if (option != null && option.score > floor && (!clear || option.shield)) options.add(option);
        }
        options.sort(Comparator.comparingDouble(Option::score).reversed());
        for (var option : options.subList(0, Math.min(8, options.size()))) {
            var route = CheckedWalk.find(level, e, p, field, option.at, now, 8, MAX_PATH);
            if (route == null || !route.begin(m, p)) continue;
            walk = route;
            TacticalTrace.log(level, e, m, "SNIPER_REPOSITION", "from", route.start(), "goal", option.at,
                    "score", option.score, "lanes", option.lanes, "shield", option.shield, "report", target);
            return;
        }
    }

    void cancel(Encounter.Member m, Pillager p) {
        if (walk != null) walk.stop(m, p);
        walk = null;
        survey = null;
    }

    static boolean canAim(Encounter e, Encounter.Member m, boolean clear, boolean loaded, long now) {
        return clear && loaded && !m.needsDraw && m.reloadStarted < 0 && !m.fieldReload.moving()
                && !e.phase.occupied(m.id) && !m.wounded.active() && !e.withdrawing()
                && now >= m.relocateUntil && now + 2 >= m.nextShot;
    }

    void tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        boolean clear = e.target != null && FireControl.clearShot(level, e, m, p, now);
        Vec3 target = clear ? m.sight : report(e, now);
        boolean pressure = TeamPhaseDirector.pinned(m, now) || now < m.hurtUntil;
        boolean changed = !Objects.equals(focus, e.target) || pressure != threatened || target == null
                || survey == null || survey.distanceToSqr(target) > 16;
        if (changed) {
            if (!Objects.equals(focus, e.target)) TeamPhaseDirector.lower(m, p);
            focus = e.target;
            threatened = pressure;
            survey = target;
            nextSurvey = now;
        }
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        // A bolt-action gun cannot reach canFire() until serviced. Never wait for readiness first.
        if (gun != null && gun.needsBolt() && !gun.bolting() && !gun.reloading() && !m.needsDraw) {
            cancel(m, p);
            GunnerBrain.stop(m, p);
            TeamPhaseDirector.lower(m, p);
            FireControl.service(level, e, m, p, now, false);
            return;
        }
        boolean loaded = TeamPhaseDirector.operable(m, gun) && gun.loadedRounds() > 0;
        boolean ready = canAim(e, m, clear, loaded, now) && gun.shootCooldownMs() <= 0
                && (gun.canFire() || p.isSprinting());
        if (walk != null) {
            var field = new CoverField(level, e.arena ? SquadManager.get(level).arena.terrain() : null);
            boolean arrived = walk.arrived(p);
            if (!changed && !ready && !arrived && loaded && walk.owns(p) && walk.valid(level, e, p, field, now, 8, MAX_PATH)) return;
            walk.stop(m, p);
            if (arrived) TacticalTrace.log(level, e, m, "SNIPER_PERCH", "pos", p.position(), "goal", walk.goal());
            walk = null;
        }
        GunnerBrain.stop(m, p);
        if (target != null) GunnerBrain.look(p, target);
        if (ready) {
            GunnerBrain.stance(m, p, true, false);
            if (m.aimSince < 0) m.aimSince = now;
            if (p.getDeltaMovement().horizontalDistanceSqr() < .003 && now >= m.nextShot)
                FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false);
            return;
        }
        TeamPhaseDirector.lower(m, p);
        if (target != null && loaded && now >= nextSurvey) {
            survey = target;
            nextSurvey = now + 25;
            choose(level, e, m, p, now, target, clear, pressure);
        }
        if (walk == null && now >= nextTrace) {
            nextTrace = now + 80;
            TacticalTrace.log(level, e, m, "SNIPER_HOLD", "pos", p.position(), "report", target, "clear", clear, "pressure", pressure);
        }
    }
}
