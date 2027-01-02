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
    private long departed, nextCoordTrace;
    final SniperCoordinator.Volley volley = new SniperCoordinator.Volley();
    final SniperTargeting targeting = new SniperTargeting();
    private boolean personal;
    private long nextTargetTrace;
    boolean moving() { return walk != null; }
    private UUID focus;
    private Vec3 survey;
    private long nextSurvey, nextTrace;
    private boolean threatened;
    private static final int RADIUS = 7;
    private static final int MAX_PATH = 11;
    private record Option(BlockPos at, double score, int lanes, boolean shield, double sector) {}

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
                                   Vec3 report, List<Point> threats, long now, boolean pressure, SniperCoordinator team) {
        if (!CheckedWalk.safe(level, e, p, field, b, now, 10)) return null;
        var feet = Vec3.atBottomCenterOf(b);
        // Never erase an existing lane's score just because a teammate has come close.
        if (!b.equals(p.blockPosition()) && team.conflicts(feet, report, p.getEyeHeight())) return null;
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
        if (!Double.isFinite(value)) return null;
        double sector = team.sector(eye, report, p.getEyeHeight());
        return new Option(b, value + sector, lanes, shield, sector);
    }

    private static SniperCoordinator surveyTeam(ServerLevel level, Encounter e, Encounter.Member self, long now) {
        var peers = new ArrayList<SniperCoordinator.Peer>();
        for (var peer : e.members.values()) {
            if (peer == self || peer.role != Role.SNIPER || peer.missingSince >= 0
                    || !(level.getEntity(peer.id) instanceof Pillager ally) || !ally.isAlive()) continue;
            var sniper = peer.sniper;
            var route = sniper.walk != null ? sniper.walk : e.breaker.scoutWalk(peer.id);
            boolean reloading = peer.reloadStarted >= 0 || peer.fieldReload.moving();
            boolean active = route != null && now <= route.expires()
                    && route.owns(ally) && !route.arrived(ally);
            var observed = SniperCoordinator.Peer.observed(ally.position(), active ? Vec3.atBottomCenterOf(route.goal()) : null,
                    sniper.departed, reloading, peer.wounded.active());
            // Protect the friendly barrel direction, never copy its enemy position as a report.
            if (sniper.personal && peer.aiming && !active && !reloading && !peer.wounded.active())
                observed = observed.guarding(ally.getViewVector(1F).scale(FireControl.range(peer.role, e.environment)));
            peers.add(observed);
        }
        return new SniperCoordinator(peers);
    }

    private void traceTurn(ServerLevel level, Encounter e, Encounter.Member m, long now, String reason) {
        if (now < nextCoordTrace) return;
        nextCoordTrace = now + 8;
        TacticalTrace.log(level, e, m, "SNIPER_TURN", "reason", reason, "target", focus);
    }

    private void choose(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, Vec3 target,
                        boolean clear, boolean pressure) {
        var field = new CoverField(level, e.arena ? SquadManager.get(level).arena.terrain() : null);
        var threats = new ArrayList<>(e.cover.threats);
        threats.add(CoverCoordinator.point(target));
        var team = surveyTeam(level, e, m, now);
        var current = evaluate(level, e, p, field, p.blockPosition(), target, threats, now, pressure, team);
        if (team.holdPosition(clear && current != null, pressure, now)) {
            nextSurvey = now + 8;
            traceTurn(level, e, m, now, clear && current != null ? "cover" : "space");
            return;
        }
        // Even with a remembered report, don't oscillate between equivalent firing squares.
        double floor = current == null ? Double.NEGATIVE_INFINITY : current.score + (clear ? 8 : 0);
        var options = new ArrayList<Option>();
        // Dense near ring, alternating far grid. Limit expensive vanilla path probes per survey.
        for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            int r = x*x + z*z;
            if (r == 0 || r > RADIUS*RADIUS || r > 9 && ((x + z + now / 25) & 1) != 0) continue;
            var b = CheckedWalk.ground(level, e, p.getBlockX() + x, p.getBlockZ() + z);
            var option = evaluate(level, e, p, field, b, target, threats, now, pressure, team);
            if (option != null && option.score > floor && (!clear || option.shield)) options.add(option);
        }
        options.sort(Comparator.comparingDouble(Option::score).reversed());
        for (var option : options.subList(0, Math.min(8, options.size()))) {
            var route = CheckedWalk.find(level, e, p, field, option.at, now, 8, MAX_PATH);
            if (route == null || !route.begin(m, p)) continue;
            walk = route;
            departed = now;
            TacticalTrace.log(level, e, m, "SNIPER_REPOSITION", "from", route.start(), "goal", option.at,
                    "score", option.score, "lanes", option.lanes, "shield", option.shield, "report", target,
                    "peers", team.peers().size(), "sector", option.sector);
            return;
        }
    }

    void cancel(Encounter.Member m, Pillager p) {
        if (walk != null) walk.stop(m, p);
        walk = null;
        survey = null;
        if (personal) m.defence.aimSince = -1;
        personal = false;
        volley.resetWait();
    }

    static boolean canAim(Encounter e, Encounter.Member m, boolean clear, boolean loaded, long now) {
        return clear && loaded && !m.needsDraw && m.reloadStarted < 0 && !m.fieldReload.moving()
                && !e.phase.occupied(m.id) && !m.wounded.active() && !e.withdrawing()
                && now >= m.relocateUntil && now + 2 >= m.nextShot;
    }

    static void raiseSecondary(Encounter.Member m, long now) {
        m.aimSince = -1; // No primary aim credit while this shooter owns a personal sight.
        m.defence.raised(now);
    }

    static String targetReason(boolean secondary, boolean wasSecondary) {
        return secondary ? "split" : wasSecondary ? "return" : "primary";
    }

    static boolean canScout(Encounter e, Encounter.Member m, boolean fit, boolean locked, int rounds) {
        return m.role == Role.SNIPER && StalemateBreaker.fighting(e) && !e.phase.occupied(m.id)
                && m.sniper.walk == null && StalemateBreaker.mobile(m, fit, locked, rounds);
    }

    void tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        // FieldReload.tick has already serviced any bolt request. Don't double-request it.
        boolean loaded = TeamPhaseDirector.operable(m, gun) && gun.loadedRounds() > 0;
        boolean pressure = TeamPhaseDirector.pinned(m, now) || now < m.hurtUntil;
        // A move releases the lane. Don't cancel its checked route on that account alone.
        // No enemy observation, aim, or shot during transit; resample after stopping.
        if (walk != null && personal && !pressure && loaded && e.target != null && !e.withdrawing()
                && e.phase.localRecovery() && now >= e.threatUntil && !walk.arrived(p) && walk.owns(p)
                && (now + 2 < m.nextShot || gun.shootCooldownMs() > 0)
                && walk.valid(level, e, p, new CoverField(level, SquadManager.get(level).arena.terrain()), now, 8, MAX_PATH))
            return;
        var alternate = targeting.select(level, e, m, p, now, gun);
        boolean clear = alternate != null || e.target != null && FireControl.clearShot(level, e, m, p, now);
        UUID victim = alternate == null ? e.target : alternate.target().getUUID();
        Vec3 target = alternate != null ? alternate.point() : clear ? m.sight : report(e, now);
        // A gap in our own observations invalidates ADS even if the UUID did not change.
        boolean switched = !Objects.equals(focus, victim) || personal != (alternate != null)
                || alternate != null && m.defence.aimSince < 0;
        // Endgame search may offer one stationary sniper a checked scout walk when the
        // rest of the team is already moving, or its clock has gone cold without a report.
        // A real shot or pressure interrupts it; otherwise keep the breaker's route until done.
        if (e.arena && e.breaker.offered(m.id, now)) {
            if (clear || pressure) e.breaker.interrupt(level, e, m, p, now, "sniper_contact");
            else {
                var peers = surveyTeam(level, e, m, now);
                boolean moving = e.breaker.owns(m.id);
                if ((moving || !peers.holdPosition(false, false, now)) && e.breaker.drive(level, e, m, p, now, peers)) {
                    if (!moving) departed = now;
                    volley.resetWait();
                    return;
                }
            }
        }
        boolean changed = switched || pressure != threatened || target == null
                || survey == null || survey.distanceToSqr(target) > 16;
        if (clear && (personal || victim.equals(targeting.recommendation(e, now))) && (switched || now >= nextTargetTrace)) {
            nextTargetTrace = now + 60;
            TacticalTrace.log(level, e, m, "SNIPER_TARGET", "victimAim", TacticalTrace.code(victim),
                    "reason", targetReason(alternate != null, personal),
                    "targetDist", p.getEyePosition().distanceTo(target), "bearing",
                    Math.toDegrees(Math.atan2(target.z - p.getZ(), target.x - p.getX())));
        }
        if (changed) {
            if (switched) {
                TeamPhaseDirector.lower(m, p);
                if (personal || alternate != null) m.defence.aimSince = -1;
            }
            personal = alternate != null;
            focus = victim;
            threatened = pressure;
            survey = target;
            nextSurvey = now;
        }
        boolean ready = canAim(e, m, clear, loaded, now) && gun.shootCooldownMs() <= 0
                && (gun.canFire() || p.isSprinting());
        if (!ready || changed) volley.resetWait();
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
            if (alternate != null) raiseSecondary(m, now);
            else if (m.aimSince < 0) m.aimSince = now;
            if (p.getDeltaMovement().horizontalDistanceSqr() < .003 && now >= m.nextShot) {
                boolean last = gun.loadedRounds() == 1;
                if (!pressure && volley.defer(e, m, victim, now, last,
                        id -> level.getEntity(id) instanceof Pillager ally && ally.isAlive())) {
                    traceTurn(level, e, m, now, last ? "last_round" : "follow_up");
                    return;
                }
                int before = m.shots;
                if (alternate == null) {
                    FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false);
                } else {
                    var result = FireControl.fireSniperSecondary(level, e, m, p, now, alternate);
                    if (result == FireControl.Outcome.END || result == FireControl.Outcome.LAST_SHOT)
                        m.defence.aimSince = -1;
                }
                volley.afterAttempt(victim, now, last, before, m.shots);
            }
            return;
        }
        TeamPhaseDirector.lower(m, p);
        if (personal) m.defence.aimSince = -1;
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
