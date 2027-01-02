package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.core.team.ShortRangePolicy.Approach;
import com.example.tacztactical.core.team.ShortRangePolicy.Mode;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.core.BlockPos;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;

/** Server-thread local fallback. Never grants a team lease, reports a shot, or resolves a hidden enemy. */
final class ShortRangeCombat {
    private final SupportWindow window = new SupportWindow();
    private boolean expired;

    // Called only from the physical SUCCESS branches, never from aim, warning or a team assignment.
    void fired(Encounter e, Encounter.Member m, UUID target, Object hand, long now) {
        if (target != null && target.equals(e.target) && !e.phase.currentPlan(e)) window.fired(now, target, m.id, hand);
    }

    // A report is a probe endpoint, NOT an aim order. Never resolve a candidate or sample hidden coordinates.
    private Map<UUID, SupportWindow.Sample> observe(ServerLevel level, Encounter e, long now, Vec3 point) {
        var samples = new HashMap<UUID, SupportWindow.Sample>();
        for (var member : e.members.values()) {
            if (ShortRangePolicy.shortGun(member.role)) continue;
            var ally = SquadManager.loaded(level, e, member.id);
            if (ally == null || !ally.isAlive() || ally.isNoAi()) continue;
            var gun = TaczGunAdapter.snapshot(ally).orElse(null);
            if (gun == null || gun.magazine() < 0 || gun.magazine() > gun.capacity()) continue;
            double range = FireControl.range(member.role, e.environment);
            double distance = ally.getEyePosition().distanceTo(e.lastSeen);
            String id = gun.gunId().toString();
            var actual = Perception.classify(id);
            boolean fit = TeamPhaseDirector.fit(ally);
            SupportWindow.State state;
            if (gun.loadedRounds() == 0 && gun.reloading() && fit && gun.capacity() > 0 && distance <= range
                    && member.role != com.example.tacztactical.core.Role.BOUNTY_HUNTER
                    && actual != null && actual != com.example.tacztactical.core.WeaponCategory.CLOSE)
                state = SupportWindow.State.EMPTY_RELOAD;
            else if (!ShortRangePolicy.effectiveSupport(member.role, actual, fit, gun.capacity(), gun.loadedRounds(), distance, range))
                continue;
            else if (!ShortRangePolicy.fresh(now, e.seenAt, 20)) state = SupportWindow.State.UNKNOWN;
            else if (!TeamPhaseDirector.ready(member, ally, gun, now) || !member.movement.canShoot()
                    || member.reloadStarted >= 0) state = SupportWindow.State.BUSY;
            else {
                var eye = ally.getEyePosition();
                var reason = new P0Diagnostics.Lane[1];
                boolean clear = eye.distanceTo(point) <= range
                        && FireControl.laneFrom(level, e, ally, eye, point, value -> reason[0] = value);
                state = clear ? SupportWindow.State.LANE : reason[0] == P0Diagnostics.Lane.UNLOADED
                        ? SupportWindow.State.UNKNOWN : SupportWindow.State.BLOCKED;
            }
            samples.put(member.id, new SupportWindow.Sample(id, ally.getMainHandItem(), state));
        }
        return samples;
    }

    ShortRangePolicy.Authority owner(Encounter e, Encounter.Member m, long now, boolean fit, boolean present,
                                     boolean formal, boolean commanded,
                                     Function<Vec3, Map<UUID, SupportWindow.Sample>> read) {
        if (!present || formal || e.lastSeen == null) window.reset();
        if (!fit || !present || formal || e.lastSeen == null)
            return ShortRangePolicy.authority(m.role, fit, present, formal, false);
        var verdict = window.sample(now, e.captain, e.target, e.members.keySet(), () -> read.apply(e.lastSeen.add(0, 1, 0)));
        // A linked generic command outside the phase director retains its original nominal-support behaviour.
        boolean supported = verdict != SupportWindow.Verdict.NONE && (commanded || verdict != SupportWindow.Verdict.EXPIRED);
        return ShortRangePolicy.authority(m.role, fit, true, false, supported);
    }

    // Runtime only. A replaced terrain order or vanilla path belongs to the new controller.
    private final Map<Encounter.Member, Leg> legs = new WeakHashMap<>();
    private final Map<Encounter.Member, ForwardHold> posts = new WeakHashMap<>();

    boolean forwardAssigned(Encounter.Member m, long now) {
        var post = posts.get(m);
        return post != null && post.assigned(now);
    }

    static boolean forwardReady(Contact report, long now, int rounds, boolean reloading, boolean wounded) {
        return report != null && report.current(now) && rounds > 0 && !reloading && !wounded;
    }

    Vec3 pivot(Encounter e, Encounter.Member m, Pillager actor, CoverField field, Vec3 point, long now) {
        var post = posts.get(m);
        if (post == null || m.peek != null || m.needsDraw || !actor.isAlive() || actor.isNoAi()
                || !ShortRangePolicy.shortGun(m.role) || !TeamPhaseDirector.fit(actor)) return null;
        var position = post.pivot(now, e.target, field, actor.position(), point);
        if (position == null) return null;
        var gun = TaczGunAdapter.snapshot(actor).orElse(null);
        return gun != null && gun.gunId() != null && gun.gunId().toString().equals(m.weapon)
                && forwardReady(contact(e, m, now), now, gun.loadedRounds(), gun.reloading() || m.reloadStarted >= 0,
                m.wounded.active()) ? position : null;
    }

    private record Leg(Vec3 goal, Path vanilla) {
        boolean owned(Encounter.Member m, Pillager p) {
            return vanilla == null ? m.terrain.owns(goal) : vanilla == p.getNavigation().getPath();
        }
    }

    record Contact(Vec3 point, boolean visual, long seenAt, boolean primary) {
        boolean current(long now) {
            return visual && ShortRangePolicy.fresh(now, seenAt, ShortRangePolicy.APPROACH_TICKS);
        }
    }

    static Contact contact(Encounter e, Encounter.Member m, long now) {
        if (e.target == null) return null;
        boolean team = ShortRangePolicy.fresh(now, e.seenAt, GunnerBrain.STALE_CONTACT_TICKS);
        if (m.sight != null && ShortRangePolicy.fresh(now, m.sightAt, ShortRangePolicy.APPROACH_TICKS)
                && (!team || e.lastSeen == null || m.sightAt >= e.seenAt)) return new Contact(m.sight, true, m.sightAt, true);
        if (!team) return null;
        if (e.lastSeen != null) return new Contact(e.lastSeen.add(0, 1, 0),
                ShortRangePolicy.fresh(now, e.seenAt, 20), e.seenAt, true);
        return e.clue == null ? null : new Contact(e.clue, false, e.seenAt, true);
    }

    static Contact nearest(Vec3 feet, Contact primary, Contact other, long now) {
        if (other == null || !other.current(now)) return primary;
        if (primary == null || !primary.current(now)) return other;
        return other.point.subtract(feet).horizontalDistanceSqr() < primary.point.subtract(feet).horizontalDistanceSqr()
                ? other : primary;
    }

    /** No team retarget, sight write or report refresh. Confirm LOS and view before taking a local sample. */
    private static Contact localContact(ServerLevel level, Encounter e, Pillager p, Contact primary,
                                        EngagementBand band, long now) {
        if (!e.arena || e.playerMode() || e.rival == null || e.target == null) return primary;
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1F);
        double radius = Math.min(band.outer() + 3, Perception.ARENA_SIGHT_RANGE * Math.sqrt(.35));
        Contact alternate = null;
        for (var candidate : CombatTarget.candidates(level, e)) {
            if (!Perception.visible(level, e, p, candidate, radius)
                    || !Perception.inView(look, candidate.getEyePosition().subtract(eye))) continue;
            boolean focus = candidate.getUUID().equals(e.target);
            var sight = new Contact(candidate.getBoundingBox().getCenter(), true, now, focus);
            if (focus) primary = sight;
            else alternate = nearest(p.position(), alternate, sight, now);
        }
        return nearest(p.position(), primary, alternate, now);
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
                || e.command.type() == OrderType.WITHDRAW_TEAM)) {
            posts.remove(m);
            return release(m, p);
        }
        // A changing support verdict or a completed terrain leg must not discard the last WALK step.
        if (forwardAssigned(m, now) && forwardHold(level, e, m, p, now, managed)) return true;
        var captain = e.captain == null ? null : SquadManager.loaded(level, e, e.captain);
        boolean present = captain != null && captain.isAlive() && e.members.containsKey(e.captain)
                && e.members.get(e.captain).role == com.example.tacztactical.core.Role.CAPTAIN;
        boolean commanded = !managed && present && e.command != null && e.command.canStart(now, true,
                SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p)));
        var owner = owner(e, m, now, TeamPhaseDirector.fit(p), present, e.phase.currentPlan(e), commanded,
                point -> observe(level, e, now, point));
        if (!commanded && expired != (window.verdict() == SupportWindow.Verdict.EXPIRED)) {
            expired = !expired;
            TacticalTrace.log(level, e, m, "SHORT_RANGE_SUPPORT", "focus", e.target,
                    "reason", window.verdict(), "graceTicks", SupportWindow.GRACE);
        }
        boolean unassigned = e.arena && managed && e.phase.localRecovery() && !commanded && !m.wounded.active()
                && TeamPhaseDirector.fit(p) && e.target != null;
        if (owner == ShortRangePolicy.Authority.DEFER
                || owner == ShortRangePolicy.Authority.SUPPORTED && m.shortMode != Mode.TEAM && !unassigned) return release(m, p);
        var leg = legs.get(m);
        if (m.peek != null || leg != null && !leg.owned(m, p)) return release(m, p);
        var primary = contact(e, m, now);
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        boolean valid = g != null && g.gunId() != null && !g.reloading() && !m.needsDraw
                && validCloseGun(g.gunId().toString(), g.capacity(), g.magazine());
        if (m.reloadStarted >= 0 || !valid || g.loadedRounds() <= 0) {
            posts.remove(m);
            boolean empty = primary != null && valid && g.loadedRounds() == 0;
            if (reloadStep(m, owner, e.arena, empty, () -> stop(m, p), () -> {
                FireControl.observeLoadout(level, e, m, g);
                return FireControl.startIndependentFieldReload(level, e, m, p, now);
            })) return true;
            return release(m, p);
        }
        FireControl.observeLoadout(level, e, m, g);
        int range = FireControl.range(m.role, e.environment);
        var band = EngagementBand.estimate(m.role, Perception.classify(m.weapon), m.handling(), g.capacity(), range);
        boolean hasSupport = owner == ShortRangePolicy.Authority.SUPPORTED;
        var report = hasSupport && !unassigned ? primary : localContact(level, e, p, primary, band, now);
        if (report == null) {
            posts.remove(m);
            return release(m, p);
        }
        double distance = p.getEyePosition().distanceTo(report.point());
        double speed = Math.max(p.getDeltaMovement().horizontalDistance(), Math.hypot(p.getX() - p.xo, p.getZ() - p.zo));
        var approach = ShortRangePolicy.approach(now, report.seenAt(), report.visual(),
                report.point().subtract(p.position()).horizontalDistance(), band, speed, false);
        if (!hasSupport && (approach == Approach.STALE || !Double.isFinite(distance) || distance <= .2)) {
            // Never feed an old lock straight back into a generic attack order. A cold report drops
            // out of contact() at the normal search threshold. Hit-only sectors stay with their owner.
            if (m.shortMode == Mode.TEAM && leg == null || e.lastSeen == null && !report.visual()) return release(m, p);
            stop(m, p);
            m.nextMove = now;
            if (g.needsBolt()) FireControl.service(level, e, m, p, now, false);
            return true;
        }
        if (!Double.isFinite(distance) || distance <= .2) return release(m, p);
        boolean near = distance <= band.outer(); // directional fire retains its own minimum separation
        double areaRange = Math.min(Perception.ARENA_SIGHT_RANGE, FireControl.shortAreaRange(m.role));
        boolean clear = report.primary() && report.visual() && (now >= m.nextShot
                || m.aimSince >= 0 && m.burst == 0 && m.nextShot - now <= 2) && g.shootCooldownMs() <= 0
                && TeamPhaseDirector.operable(m, g) && !e.phase.occupied(m.id) && m.peek == null
                && FireControl.clearShot(level, e, m, p, now);
        var mode = ShortRangePolicy.decide(m.role, !present, hasSupport, true,
                g.loadedRounds() > 0, clear ? p.getEyePosition().distanceTo(m.sight) : distance, range, clear);
        if (e.arena && !near && report.current(now) && approach == Approach.RUN
                && (mode == Mode.ADVANCE || unassigned && mode == Mode.TEAM)) {
            if (holdForward(level, e, m, p, now, report, band, g, distance, managed)) return true;
            // Nominal rear support does not imply a usable fire plan. A free scout may
            // take the same controlled bound as an independent short gun, not a shot.
            if (unassigned && mode == Mode.TEAM && now >= m.nextMove
                    && e.phase.canOpen(e, m, now, distance, range)) {
                m.nextMove = now + 12 + m.slot % 4;
                if (startBound(level, e, m, p, report, band, now, speed)) return true;
            }
        } else if (near || !report.current(now)) posts.remove(m);
        if (mode == Mode.TEAM) {
            release(m, p);
            // Leave personal close shots, peeks and ordinary movement to their existing owners.
            if (m.peek != null || (near && m.sight != null && ShortRangePolicy.fresh(now, m.sightAt, 10))) return false;
        } else {
            p.getLookControl().setLookAt(report.point().x, report.point().y, report.point().z, 30F, 25F);
            if (m.shortMode != mode) {
                stop(m, p);
                m.nextMove = now;
                m.aimSince = -1;
                m.burst = 0;
                m.shortMode = mode;
                m.shortStep = p.position();
                TacticalTrace.log(level, e, m, "SHORT_RANGE_INDEPENDENT", "mode", mode, "captainLost", !present,
                        "distance", distance, "outer", band.outer(), "pos", p.position());
            }
            if (mode == Mode.ADVANCE && approach == Approach.RUN
                    && (leg == null || safe(p.position(), report, leg.goal(), speed, now)
                    && safePath(p, report, speed, now))) {
                // Only a safe approach can resume RUN after a rejected shot.
                boolean weaponWindow = !g.needsBolt() && TeamPhaseDirector.operable(m, g)
                        && g.canFire() && g.shootCooldownMs() <= 0 && !(e.arena && m.role.needsWarningShot() && !m.warned);
                boolean candidate = !near && ShortRangePolicy.directional(report.visual(), weaponWindow,
                        g.loadedRounds(), g.capacity(), distance, areaRange, false);
                var gait = advanceStep(m, now, candidate, () -> FireControl.lane(level, e, p, report.point()), () -> {
                    stop(m, p);
                    if (!p.getNavigation().isDone()) return FireControl.Outcome.WAIT;
                    raise(m, p, report.point(), now);
                    return FireControl.fireDirectional(level, e, m, p, now, report.point(), false);
                });
                if (gait == MovementState.RUN) {
                    GunnerBrain.stance(m, p, false, false);
                    advance(level, e, m, p, report, band, now, speed);
                    if (g.needsBolt()) FireControl.service(level, e, m, p, now, false);
                }
                return true;
            }
            if (leg != null) TacticalTrace.log(level, e, m, "SHORT_RANGE_BRAKE", "distance", distance,
                    "outer", band.outer(), "age", now - report.seenAt(), "primary", report.primary(), "pos", p.position());
            stop(m, p);
            m.nextMove = now;
            if (g.needsBolt()) FireControl.service(level, e, m, p, now, false);
            if (mode == Mode.ENGAGE && report.primary() && FireControl.clearShot(level, e, m, p, now)) {
                raise(m, p, m.sight, now);
                FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false);
                return true;
            }
        }
        return directional(level, e, m, p, now, g, report, distance, areaRange, near, mode, managed);
    }

    /** Team FLANK/MOVE may still drive a short gun, but never through an occupied forward cover. */
    boolean forwardHold(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean managed) {
        if (!ShortRangePolicy.shortGun(m.role) || !e.arena && !forwardAssigned(m, now)) return false;
        if (m.wounded.active() || m.reloadStarted >= 0 || m.needsDraw || m.peek != null
                || !TeamPhaseDirector.fit(p) || e.withdrawing() || e.paused() || e.waiting()
                || now < m.relocateUntil || e.phase.openReloading(m.id) || e.phase.rejoining(m.id)) {
            posts.remove(m);
            return false;
        }
        var primary = contact(e, m, now);
        if (primary == null || !primary.current(now)) {
            posts.remove(m);
            return release(m, p);
        }
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (g == null || g.gunId() == null || !validCloseGun(g.gunId().toString(), g.capacity(), g.magazine())) {
            posts.remove(m);
            return false;
        }
        int range = FireControl.range(m.role, e.environment);
        var band = EngagementBand.estimate(m.role, Perception.classify(m.weapon), m.handling(), g.capacity(), range);
        if (forwardAssigned(m, now)) primary = localContact(level, e, p, primary, band, now);
        return holdForward(level, e, m, p, now, primary, band, g,
                p.getEyePosition().distanceTo(primary.point()), managed);
    }

    private boolean holdForward(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                Contact report, EngagementBand band, TaczGunAdapter.State g, double distance,
                                boolean managed) {
        if (!Double.isFinite(distance) || m.needsDraw || m.peek != null
                || g == null || g.gunId() == null || !g.gunId().toString().equals(m.weapon)
                || !forwardReady(report, now, g.loadedRounds(), g.reloading() || m.reloadStarted >= 0, m.wounded.active())
                || !validCloseGun(g.gunId().toString(), g.capacity(), g.magazine())) {
            posts.remove(m);
            return false;
        }
        int range = FireControl.range(m.role, e.environment);
        double areaRange = Math.min(Perception.ARENA_SIGHT_RANGE, FireControl.shortAreaRange(m.role));
        if (report.primary() && report.visual() && distance <= range && !e.phase.occupied(m.id)
                && TeamPhaseDirector.operable(m, g) && now >= m.nextShot && g.shootCooldownMs() <= 0
                && FireControl.clearShot(level, e, m, p, now)) {
            posts.remove(m);
            stop(m, p);
            raise(m, p, m.sight, now);
            FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false);
            return true;
        }
        if (!ShortRangePolicy.safeClearance(distance, 0, now - report.seenAt()) || now < m.nextShot && distance <= range) {
            posts.remove(m);
            return false;
        }
        var post = posts.computeIfAbsent(m, ignored -> new ForwardHold());
        var recent = rejected.get(m);
        var goal = post.choose(level, e, m, p, now, report, band.outer(), Math.max(range, areaRange),
                pivot -> supportedAtPivot(level, e, m, pivot, report.point(), now),
                point -> (recent == null || recent.allows(p.position(), point, now)) && unclaimed(m, point, now));
        if (goal == null && !post.assigned(now)) return false;
        OpenProne.release(p);
        m.nextMove = now;
        if (goal == null) {
            stop(m, p);
            return true;
        }
        boolean parked = post.parked();
        if (parked) stop(m, p);
        else {
            boolean moved = toPost(level, e, m, p, now, goal, report, post.gait(p.position()),
                    Math.max(p.getDeltaMovement().horizontalDistance(), .2));
            post.route(now, moved);
            if (!moved) {
                stop(m, p);
                return true;
            }
        }
        distance = p.getEyePosition().distanceTo(report.point());
        if (g.needsBolt()) FireControl.service(level, e, m, p, now, false);
        if (!parked && m.movement == MovementState.RUN) {
            GunnerBrain.stance(m, p, false, false);
            return true;
        }
        if (parked && report.primary() && distance <= range && FireControl.clearShot(level, e, m, p, now)) {
            raise(m, p, m.sight, now);
            FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false);
            return true;
        }
        raise(m, p, report.point(), now);
        return directional(level, e, m, p, now, g, report, distance, areaRange, false, Mode.ADVANCE, managed);
    }

    /** A rear gun only unlocks the hold after it has actually reached a protected lane at the pivot. */
    private static boolean supportedAtPivot(ServerLevel level, Encounter e, Encounter.Member self,
                                            Vec3 pivot, Vec3 point, long now) {
        for (var a : e.members.values()) {
            if (a == self || ShortRangePolicy.shortGun(a.role) || a.missingSince >= 0 || a.wounded.active()
                    || a.reloadStarted >= 0 || a.needsDraw || a.hurtUntil > now || TeamPhaseDirector.pinned(a, now)) continue;
            var actor = SquadManager.loaded(level, e, a.id);
            if (actor == null || !actor.isAlive() || actor.isNoAi() || !TeamPhaseDirector.fit(actor)) continue;
            var gun = TaczGunAdapter.snapshot(actor).orElse(null);
            if (gun == null || gun.gunId() == null || !gun.gunId().toString().equals(a.weapon)
                    || gun.reloading() || gun.loadedRounds() <= 0
                    || !TeamPhaseDirector.ready(a, actor, gun, now)) continue;
            var eye = actor.getEyePosition();
            if (eye.distanceTo(point) > FireControl.range(a.role, e.environment)
                    || actor.position().distanceTo(pivot) > 12
                    || !ForwardHold.bounded(actor.position(), pivot, point)
                    || !Perception.loadedBetween(level, eye, point)
                    || !FireControl.laneFrom(level, e, actor, eye, point)) continue;
            return true;
        }
        return false;
    }

    // Keep negative route evidence separate from the short-lived post/lease. It can only
    // remove a candidate, never make a path reachable or claim a station for someone else.
    private final java.util.Map<Encounter.Member, RejectedBounds> rejected = new java.util.WeakHashMap<>();

    static final class RejectedBounds {
        private final java.util.LinkedHashMap<BlockPos, Long> until = new java.util.LinkedHashMap<>();
        private Vec3 origin;

        void record(Vec3 here, Vec3 goal, long now) {
            if (origin == null || here.distanceToSqr(origin) >= 4) {
                origin = here;
                until.clear();
            }
            until.values().removeIf(expiry -> now >= expiry);
            until.putLast(BlockPos.containing(goal), now + 48);
            if (until.size() > 6) until.pollFirstEntry();
        }

        boolean allows(Vec3 here, Vec3 goal, long now) {
            return origin == null || here.distanceToSqr(origin) >= 4
                    || now >= until.getOrDefault(BlockPos.containing(goal), Long.MIN_VALUE);
        }
    }

    private boolean unclaimed(Encounter.Member self, Vec3 goal, long now) {
        return posts.entrySet().stream().noneMatch(entry -> entry.getKey() != self && entry.getValue().claims(goal, now));
    }

    private boolean toPost(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                           Vec3 goal, Contact report, MovementState gait, double speed) {
        if (!report.current(now) || gait == MovementState.RUN && !safe(p.position(), report, goal, speed, now)) return false;
        if (e.arena) {
            if (!m.terrain.owns(goal)) stop(m, p);
            if (!m.terrain.toStation(level, e, m, p, goal, gait) || !m.terrain.owns(goal)
                    || m.terrain.stalledStation(goal)) return false;
        } else {
            // No overlay: never use the generic 14-block clamp or accept a partial vanilla path.
            var leg = legs.get(m);
            if (leg == null || leg.goal() != goal || !leg.owned(m, p) || p.getNavigation().isDone()) {
                stop(m, p);
                if (!Perception.loadedBetween(level, p.position(), goal)) return false;
                var exact = p.getNavigation().createPath(BlockPos.containing(goal), 0);
                if (exact == null || !exact.canReach() || exact.getEndNode() == null
                        || !exact.getEndNode().asBlockPos().equals(BlockPos.containing(goal))
                        || !p.getNavigation().moveTo(exact, gait.speedMultiplier())) return false;
            }
        }
        if (!safePath(p, report, speed, now)) return false;
        Path path = p.getNavigation().getPath();
        if (!e.arena && (path == null || path.isDone())) return false;
        var field = CoverFront.field(level, e);
        if (path != null) for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); ++i) {
            var node = path.getEntityPosAtNode(p, i);
            var block = BlockPos.containing(node);
            if (!ForwardHold.bounded(node, goal, report.point())
                    || !field.walkable(new Foot(block.getX(), block.getY(), block.getZ()))) return false;
        }
        if (!e.arena) {
            p.getNavigation().setSpeedModifier(gait.speedMultiplier());
            GunnerBrain.movement(m, p, gait);
        }
        legs.put(m, new Leg(goal, e.arena ? null : path));
        return true;
    }

    private static boolean directional(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                       TaczGunAdapter.State g, Contact report, double distance, double areaRange,
                                       boolean near, Mode mode, boolean managed) {
        boolean ready = now >= m.nextShot && now >= m.nextDirectional && TeamPhaseDirector.operable(m, g)
                && g.canFire() && g.shootCooldownMs() <= 0 && m.movement.canShoot() && !p.isSprinting();
        if (ShortRangePolicy.directional(report.visual(), ready, g.loadedRounds(), g.capacity(), distance,
                areaRange, near)) {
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

    private void stop(Encounter.Member m, Pillager p) {
        legs.remove(m);
        GunnerBrain.stop(m, p);
    }

    boolean release(Encounter.Member m, Pillager p) {
        var leg = legs.remove(m);
        return handoff(m, leg != null && leg.owned(m, p), () -> GunnerBrain.stop(m, p));
    }

    static boolean handoff(Encounter.Member m, boolean ownRoute, Runnable stop) {
        if (ownRoute) {
            stop.run();
            m.nextMove = 0;
        }
        if (m.shortMode != Mode.TEAM) {
            m.shortMode = Mode.TEAM;
            m.shortStep = null;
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

    static boolean safe(Vec3 feet, Contact report, Vec3 goal, double speed, long now) {
        return report.current(now) && ShortRangePolicy.safeLeg(report.point.x - feet.x, report.point.z - feet.z,
                goal.x - feet.x, goal.z - feet.z, speed, now - report.seenAt);
    }

    private static boolean safePath(Pillager p, Contact report, double speed, long now) {
        Path path = p.getNavigation().getPath();
        if (path == null || path.isDone()) return true; // TerrainWalker may use a direct short step.
        Vec3 axis = report.point.subtract(p.position());
        double length = axis.horizontalDistance();
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); ++i) {
            var node = path.getEntityPosAtNode(p, i);
            double clearance = ((report.point.x - node.x) * axis.x + (report.point.z - node.z) * axis.z) / length;
            if (!ShortRangePolicy.safeClearance(clearance, speed, now - report.seenAt)) return false;
        }
        return true;
    }

    private void advance(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                         Contact report, EngagementBand band, long now, double speed) {
        Vec3 point = report.point();
        if (m.shortStep != null && p.position().subtract(m.shortStep).horizontalDistanceSqr() >= 16) {
            TacticalTrace.log(level, e, m, "SHORT_RANGE_STEP", "from", m.shortStep, "pos", p.position(),
                    "distance", p.getEyePosition().distanceTo(point), "outer", band.outer());
            m.shortStep = p.position();
        }
        if (now < m.nextMove) return;
        m.nextMove = now + 12 + m.slot % 4;
        if (!startBound(level, e, m, p, report, band, now, speed)) stop(m, p);
    }

    /** GunnerBrain has already applied the mover lease, retreat and directive gates. */
    void orderedAdvance(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var report = contact(e, m, now);
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        if (gun != null && gun.gunId() != null && gun.gunId().toString().equals(m.weapon)
                && validCloseGun(m.weapon, gun.capacity(), gun.magazine()) && !m.needsDraw && m.peek == null
                && TeamPhaseDirector.fit(p) && !e.phase.openReloading(m.id) && !e.phase.rejoining(m.id)
                && forwardReady(report, now, gun.loadedRounds(), gun.reloading() || m.reloadStarted >= 0, m.wounded.active())) {
            var band = EngagementBand.estimate(m.role, Perception.classify(m.weapon), m.handling(), gun.capacity(),
                    FireControl.range(m.role, e.environment));
            report = localContact(level, e, p, report, band, now);
            if (startBound(level, e, m, p, report, band, now, p.getDeltaMovement().horizontalDistance())) return;
        }
        stop(m, p);
        m.advanceLease = now; // no useful wall: yield this mover slot, not the whole plan
    }

    private boolean startBound(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                               Contact report, EngagementBand band, long now, double speed) {
        if (now < e.threatUntil || !HazardSensor.cool(level, p.blockPosition())
                || ShortRangePolicy.approach(now, report.seenAt(), report.visual(),
                report.point().subtract(p.position()).horizontalDistance(), band, speed, false) != Approach.RUN) return false;
        var field = CoverFront.field(level, e);
        var post = posts.computeIfAbsent(m, ignored -> new ForwardHold());
        double range = Math.max(FireControl.range(m.role, e.environment),
                Math.min(Perception.ARENA_SIGHT_RANGE, FireControl.shortAreaRange(m.role)));
        boolean opening = report.primary() && e.phase.canOpen(e, m, now, p.getEyePosition().distanceTo(report.point()),
                FireControl.range(m.role, e.environment));
        if (opening && (m.needsDraw || m.reloadStarted >= 0 || !TeamPhaseDirector.fit(p)
                || ForwardHold.crossing(level, e, p, report.point()) && !ForwardHold.accompanied(level, e, m, p, report.point())))
            return false;
        var recent = rejected.get(m);
        java.util.function.Predicate<Foot> free = f -> (recent == null || recent.allows(p.position(), CoverField.center(f), now))
                && unclaimed(m, CoverField.center(f), now)
                && ForwardHold.available(level, e, m, p, field, f, now);
        java.util.function.Predicate<Foot> lane = f -> ForwardHold.lane(level, e, p, f, report.point(), range);
        var goal = opening ? post.beginOpening(field, e.target, p.position(), report, now, band.outer(), speed, free, lane)
                : post.begin(field, e.target, p.position(), report, now, band.outer(), speed, free, lane);
        // The flat search cannot see a tuck on another contour. Only spend an already granted
        // short-gun slot, and never displace a different scout or create a firing assignment.
        if (goal == null && e.arena && e.rival != null && !e.playerMode() && e.phase.localRecovery()
                && !e.withdrawing() && !e.paused() && !e.waiting() && !post.assigned(now)
                && report.visual() && report.primary() && now - report.seenAt() <= 12 && e.captain != null
                && SupportStation.hasPartner(level, e, m, p, now)
                && posts.entrySet().stream().noneMatch(a -> a.getKey() != m && a.getValue().assigned(now)
                        && !a.getValue().parked())) {
            var gun = TaczGunAdapter.snapshot(p).orElse(null);
            var captain = SquadManager.loaded(level, e, e.captain);
            if (captain != null && captain.isAlive() && !captain.isNoAi() && TeamPhaseDirector.fit(captain)
                    && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))
                    && gun != null && gun.gunId() != null && gun.gunId().toString().equals(m.weapon)
                    && TeamPhaseDirector.ready(m, p, gun, now)
                    && HillBound.allowed(e.phase.localRecovery(), report.current(now), TeamPhaseDirector.fit(p),
                    gun.reloading() || m.reloadStarted >= 0 || m.needsDraw || m.peek != null || m.wounded.active(),
                    gun.loadedRounds(), m.hurtUntil > now || TeamPhaseDirector.pinned(m, now)
                    || ForwardHold.crossing(level, e, p, report.point()) && !ForwardHold.accompanied(level, e, m, p, report.point()))) {
                var start = new Foot(p.getBlockX(), p.getBlockY(), p.getBlockZ());
                goal = post.beginSlope(field, field.slopeSteps(start), e.target, p.position(), report, now,
                        band.outer(), speed, f -> free.test(f) && SquadCoordinationPolicy.inCommandRange(true,
                        captain.position().distanceToSqr(CoverField.center(f))), opening);
            }
        }
        if (goal == null) {
            TacticalTrace.log(level, e, m, "STRONGPOINT_WAIT", "pos", p.position(), "report", report.point());
            return false;
        }
        OpenProne.release(p);
        var gait = post.gait(p.position());
        if (!toPost(level, e, m, p, now, goal, report, gait, speed)) {
            rejected.computeIfAbsent(m, ignored -> new RejectedBounds()).record(p.position(), goal, now);
            post.failed(now);
            stop(m, p);
            TacticalTrace.log(level, e, m, "FORWARD_BRAKE", "reason", "route_rejected", "goal", goal);
            return false;
        }
        if (opening) {
            TacticalTrace.log(level, e, e.members.get(e.captain), "TEAM_PHASE", "plan", now,
                    "phase", "OPENING_CONTACT", "scope", "recovery", "focus", e.target);
            TacticalTrace.log(level, e, m, "TEAM_ASSIGN", "plan", now, "duty", "SCOUT",
                    "scope", "recovery", "goal", goal, "gait", gait);
        }
        TacticalTrace.log(level, e, m, "FORWARD_APPROACH", "pos", p.position(), "goal", goal,
                "report", report.point(), "age", now - report.seenAt(), "gait", gait, "source", "strongpoint");
        return true;
    }
}
