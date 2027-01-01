package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.core.team.ShortRangePolicy.Mode;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

/** Server-thread local fallback. Never grants a team lease, reports a shot, or resolves a hidden enemy. */
final class ShortRangeCombat {
    private long sampled = -1;
    private boolean supported;

    // Freeze one physical support verdict for all short guns this tick, including unlinked survivors.
    private boolean support(ServerLevel level, Encounter e, long now) {
        if (sampled == now) return supported;
        sampled = now;
        supported = false;
        if (e.lastSeen == null) return false;
        for (var member : e.members.values()) {
            if (ShortRangePolicy.shortGun(member.role)) continue;
            var ally = SquadManager.loaded(level, e, member.id);
            if (ally == null || !ally.isAlive() || ally.isNoAi()) continue;
            var gun = TaczGunAdapter.snapshot(ally).orElse(null);
            double range = FireControl.range(member.role, e.environment);
            double distance = ally.getEyePosition().distanceTo(e.lastSeen);
            if (gun != null && gun.magazine() >= 0 && gun.magazine() <= gun.capacity()
                    && ShortRangePolicy.effectiveSupport(member.role, Perception.classify(gun.gunId().toString()),
                    TeamPhaseDirector.fit(ally), gun.capacity(), gun.loadedRounds(), distance, range)) {
                supported = true;
                break;
            }
        }
        return supported;
    }

    record Contact(Vec3 point, boolean visual) {}

    static Contact contact(Encounter e, Encounter.Member m, long now) {
        if (e.target == null) return null;
        if (m.sight != null && ShortRangePolicy.fresh(now, m.sightAt, 10)) return new Contact(m.sight, true);
        if (!ShortRangePolicy.fresh(now, e.seenAt, GunnerBrain.STALE_CONTACT_TICKS)) return null;
        if (e.lastSeen != null) return new Contact(e.lastSeen.add(0, 1, 0), ShortRangePolicy.fresh(now, e.seenAt, 20));
        // Approximate incoming hit sectors can guide a walk but are never a firing solution.
        return e.clue == null ? null : new Contact(e.clue, false);
    }

    // A replacement rifle must not inherit close-weapon movement or fire just because it has ammo.
    static boolean validCloseGun(String id, int capacity, int magazine) {
        return capacity > 0 && magazine >= 0 && magazine <= capacity
                && Perception.classify(id) == com.example.tacztactical.core.WeaponCategory.CLOSE;
    }

    // An accepted physical reload may outlive a contact. Never infer a START from stopping.
    static boolean reloadStep(Encounter.Member m, ShortRangePolicy.Authority owner, boolean arena,
                              boolean freshEmptyGun, Runnable stop, java.util.function.BooleanSupplier request) {
        if (!arena || owner != ShortRangePolicy.Authority.LOCAL || m.reloadStarted < 0 && !freshEmptyGun) return false;
        stop.run();
        return m.reloadStarted >= 0 || request.getAsBoolean();
    }

    boolean tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean managed) {
        if (!ShortRangePolicy.shortGun(m.role)) return false;
        if (!p.isAlive() || p.isNoAi() || e.withdrawing()
                || e.paused() || e.waiting() || e.reactingToFirstContact(now) || now < m.relocateUntil
                || e.phase.openReloading(m.id) || e.phase.rejoining(m.id)
                || e.command != null && (e.command.type() == OrderType.WITHDRAW_REAR
                || e.command.type() == OrderType.WITHDRAW_TEAM)) return release(m, p);
        var captain = e.captain == null ? null : SquadManager.loaded(level, e, e.captain);
        boolean present = captain != null && captain.isAlive() && e.members.containsKey(e.captain)
                && e.members.get(e.captain).role == com.example.tacztactical.core.Role.CAPTAIN;
        var owner = ShortRangePolicy.authority(m.role, TeamPhaseDirector.fit(p), present,
                e.phase.currentPlan(e), present && support(level, e, now));
        if (owner == ShortRangePolicy.Authority.DEFER
                || owner == ShortRangePolicy.Authority.SUPPORTED && m.shortMode != Mode.TEAM) return release(m, p);
        var report = contact(e, m, now);
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        boolean valid = g != null && !g.reloading() && !m.needsDraw
                && validCloseGun(g.gunId().toString(), g.capacity(), g.magazine());
        if (m.reloadStarted >= 0 || report == null || !valid || g.loadedRounds() <= 0) {
            boolean empty = report != null && valid && g.loadedRounds() == 0;
            if (reloadStep(m, owner, e.arena, empty, () -> GunnerBrain.stop(m, p), () -> {
                FireControl.observeLoadout(level, e, m, g);
                return FireControl.startIndependentFieldReload(level, e, m, p, now);
            })) return true;
            return release(m, p);
        }
        FireControl.observeLoadout(level, e, m, g);
        int range = FireControl.range(m.role, e.environment);
        var band = EngagementBand.estimate(m.role, Perception.classify(m.weapon), m.handling(), g.capacity(), range);
        double distance = p.getEyePosition().distanceTo(report.point());
        if (!Double.isFinite(distance) || distance <= .2) return release(m, p);
        boolean near = distance <= band.outer();
        boolean hasSupport = owner == ShortRangePolicy.Authority.SUPPORTED;
        boolean clear = !hasSupport && near && report.visual() && FireControl.lane(level, e, p, report.point());
        var mode = ShortRangePolicy.decide(m.role, !present, hasSupport, true,
                g.loadedRounds() > 0, distance, band, clear);
        if (mode == Mode.TEAM) {
            release(m, p);
            // Leave personal close shots, peeks and ordinary movement to their existing owners.
            if (m.peek != null || (near && m.sight != null && ShortRangePolicy.fresh(now, m.sightAt, 10))) return false;
        } else {
            if (m.peek != null) m.peek.cancel(level, e, m, p, now, "short_independent", false);
            if (m.shortMode != mode) {
                GunnerBrain.stop(m, p);
                m.nextMove = now;
                m.aimSince = -1;
                m.burst = 0;
                m.shortMode = mode;
                m.shortStep = p.position();
                TacticalTrace.log(level, e, m, "SHORT_RANGE_INDEPENDENT", "mode", mode, "captainLost", !present,
                        "distance", distance, "outer", band.outer(), "pos", p.position());
            }
            if (mode == Mode.ADVANCE) {
                // A sprint can be stopped for a shot. FireControl still checks the actual post-stop
                // pose and both rays. In-band ADVANCE already failed the direct lane check above.
                boolean weaponWindow = !g.needsBolt() && TeamPhaseDirector.operable(m, g)
                        && g.canFire() && g.shootCooldownMs() <= 0 && !(e.arena && m.role.needsWarningShot() && !m.warned);
                boolean candidate = !near && ShortRangePolicy.directional(report.visual(), weaponWindow,
                        g.loadedRounds(), g.capacity(), distance, Perception.ARENA_SIGHT_RANGE, false);
                var gait = advanceStep(m, now, candidate, () -> FireControl.lane(level, e, p, report.point()), () -> {
                    GunnerBrain.stop(m, p);
                    if (!p.getNavigation().isDone()) return FireControl.Outcome.WAIT;
                    raise(m, p, report.point(), now);
                    return FireControl.fireDirectional(level, e, m, p, now, report.point(), false);
                });
                if (gait == MovementState.RUN) {
                    GunnerBrain.stance(m, p, false, false);
                    advance(level, e, m, p, report.point(), band, now, gait);
                    if (g.needsBolt()) FireControl.service(level, e, m, p, now, false);
                }
                return true;
            }
            GunnerBrain.stop(m, p);
            if (g.needsBolt()) FireControl.service(level, e, m, p, now, false);
            if (mode == Mode.ENGAGE && FireControl.clearShot(level, e, m, p, now)) {
                raise(m, p, m.sight, now);
                FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false);
                return true;
            }
        }
        boolean ready = now >= m.nextShot && now >= m.nextDirectional && TeamPhaseDirector.operable(m, g)
                && g.canFire() && g.shootCooldownMs() <= 0 && m.movement.canShoot() && !p.isSprinting();
        if (ShortRangePolicy.directional(report.visual(), ready, g.loadedRounds(), g.capacity(), distance,
                Perception.ARENA_SIGHT_RANGE, near)) {
            if (managed && mode == Mode.TEAM) GunnerBrain.stop(m, p);
            raise(m, p, report.point(), now);
            var outcome = FireControl.fireDirectional(level, e, m, p, now, report.point(), !p.getNavigation().isDone());
            if (TeamPhaseDirector.fired(outcome)) {
                m.nextDirectional = now + (near ? 8 : 24);
                m.aimSince = -1;
                m.burst = 0;
                return true;
            }
        }
        return mode != Mode.TEAM;
    }

    /** Only an actual shot leaves the gunner stopped. A rejected sample must not restart run windup every tick. */
    static MovementState advanceStep(Encounter.Member m, long now, boolean candidate,
                                     java.util.function.BooleanSupplier lane,
                                     java.util.function.Supplier<FireControl.Outcome> stopAndFire) {
        boolean fired = false;
        if (candidate && now >= m.nextShot && now >= m.nextDirectional && lane.getAsBoolean()) {
            fired = TeamPhaseDirector.fired(stopAndFire.get());
            m.nextMove = now; // stop() discarded the route, even if TaCZ rejected the shot
            m.nextDirectional = now + (fired ? 24 : 8);
            m.aimSince = -1;
            m.burst = 0;
        }
        return ShortRangePolicy.independentAdvanceGait(fired);
    }

    private static void raise(Encounter.Member m, Pillager p, Vec3 point, long now) {
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30F, 25F);
        GunnerBrain.stance(m, p, true, false);
        if (m.aimSince < 0) m.aimSince = now;
    }

    private static boolean release(Encounter.Member m, Pillager p) {
        if (m.shortMode != Mode.TEAM) {
            GunnerBrain.stop(m, p);
            m.shortMode = Mode.TEAM;
            m.shortStep = null;
            m.nextMove = 0;
            m.aimSince = -1;
            m.burst = 0;
        }
        return false;
    }

    static Vec3 waypoint(Vec3 feet, Vec3 contact, double ideal, int slot) {
        var delta = contact.subtract(feet);
        var forward = new Vec3(delta.x, 0, delta.z).normalize();
        double step = Math.clamp(delta.horizontalDistance() - ideal, 0, 12);
        // If already close but occluded, shift to reopen a lane rather than shoot the wall.
        double side = ((slot & 1) == 0 ? 1 : -1) * (step < 1 ? 3 : 1);
        return feet.add(forward.scale(step)).add(-forward.z * side, 0, forward.x * side);
    }

    private static void advance(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                Vec3 point, EngagementBand band, long now, MovementState gait) {
        if (m.shortStep != null && p.position().subtract(m.shortStep).horizontalDistanceSqr() >= 16) {
            TacticalTrace.log(level, e, m, "SHORT_RANGE_STEP", "from", m.shortStep, "pos", p.position(),
                    "distance", p.getEyePosition().distanceTo(point), "outer", band.outer());
            m.shortStep = p.position();
        }
        m.terrain.tick(level, e, m, p, now, now < m.nextMove);
        if (now < m.nextMove) return;
        m.nextMove = now + 12 + m.slot % 4;
        Vec3 goal = waypoint(p.position(), point, band.ideal(), m.slot);
        if (e.arena) {
            var map = SquadManager.get(level).arena.terrain();
            goal = map == null ? null : GunnerBrain.searchGoal(map, p.blockPosition(), goal);
            if (goal == null || !m.terrain.move(level, e, m, p, goal, gait)) GunnerBrain.stop(m, p);
        } else GunnerBrain.move(level, e, m, p, goal, gait == MovementState.RUN);
    }
}
