package com.example.tacztactical.runtime;

import com.example.tacztactical.core.AccuracyModel;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.WeaponHandling;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

final class FireControl {
    private FireControl() {}

    static boolean refreshHandling(Encounter.Member m, TaczGunAdapter.State state) {
        var sample = new WeaponHandling(state.weightKg(), state.aimSeconds(), state.drawSeconds(), state.sprintSeconds());
        return m.updateHandling(state.gunId().toString(), sample);
    }

    static void observeLoadout(ServerLevel level, Encounter e, Encounter.Member m, TaczGunAdapter.State state) {
        if (!refreshHandling(m, state)) return;
        var h = m.handling();
        TacticalTrace.log(level, e, m, "LOADOUT_HANDLING", "weapon", m.weapon, "weightKg", h.weightKg(),
                "aimSeconds", h.aimSeconds(), "drawSeconds", h.drawSeconds(), "sprintSeconds", h.sprintSeconds(),
                "band", h.band(), "settleBonus", h.settleBonusTicks(), "deliberateSupport", h.deliberateSupport(m.role));
    }

    static boolean optionalMgWindow(Encounter e, Encounter.Member m, int rounds, int capacity, boolean safeWindow) {
        return rounds > 0 && MachineGunCoordinator.paired(e, m) && MachineGunCoordinator.free(e, m)
                && FieldReload.required(rounds, capacity, safeWindow && m.burst == 0 && m.peek == null
                && !e.phase.busyForReload(m.id), e.phase.needsFire(m.id), false);
    }

    /** Service a real gun; do not overwrite the stack or fabricate a damage event. */
    static boolean service(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean safeWindow) {
        var state = TaczGunAdapter.snapshot(p).orElse(null);
        observedReload(level, e, m, p, now, state);
        if (state == null) {
            m.needsDraw = true;
            m.nextDraw = now + 40;
            return false;
        }
        observeLoadout(level, e, m, state);
        if (state.reloading() || state.bolting() || state.drawCooldownMs() > 0) return false;
        if (state.needsBolt()) {
            bolt(level, e, m, p);
            return false;
        }
        boolean empty = state.loadedRounds() == 0;
        if (safeWindow && MachineGunCoordinator.paired(e, m)) {
            boolean optional = optionalMgWindow(e, m, state.loadedRounds(), state.capacity(), true);
            e.phase.machineGuns.trace(level, e, m, now, "MG_RELOAD_CHECK", "reason", empty ? "empty"
                    : 3L * state.loadedRounds() >= state.capacity() ? "above_threshold" : optional ? "window" : "assigned");
            // FieldReload vetoes a clear lane before startReload, and may lower the gun
            // or begin a detour otherwise. Keep the last gun up BEFORE either happens.
            if (optional && !e.paused() && !e.waiting() && !e.withdrawing() && !e.conflict.evacuating(m.id)
                    && p.isAlive() && !p.isNoAi() && !p.isSprinting() && m.movement.canShoot()
                    && TeamPhaseDirector.operable(m, state) && state.shootCooldownMs() <= 0 && TaczGunAdapter.unlocked(p)
                    && e.phase.machineGuns.deferReload(level, e, m, p, now, state.loadedRounds())) return state.canFire();
        }
        if (empty || (safeWindow && (long) state.loadedRounds() * 3 < state.capacity()
                && (e.arena || m.role != Role.MACHINE_GUNNER))) {
            return !m.fieldReload.service(level, e, m, p, now, state, safeWindow) && !empty && state.canFire();
        }
        // The warning is a made-up effect, so it must not bypass the real gun's readiness.
        if (m.role.needsWarningShot() && !m.warned && !state.canFire()) return false;
        return state.shootCooldownMs() <= 0;
    }

    /** OPEN is an optional independent authority; never issue two physical requests. */
    static boolean startOpenReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!e.arena || !e.phase.startReserved(m.id, now) || m.reloadStarted >= 0) return false;
        var hand = p.getMainHandItem();
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!TeamPhaseDirector.operable(m, g) || g.shootCooldownMs() != 0 || !TaczGunAdapter.unlocked(p)
                || !g.gunId().toString().equals(m.weapon) || 3L * g.loadedRounds() > g.capacity()
                || g.aiming() || g.prone() || !startReload(level, e, m, p, now, g)) return false;
        // TaCZ callbacks can revoke the command synchronously. Physical accounting is still required.
        e.phase.openFeeds.put(m.id, new OpenFeed<>(hand, g.gunId().toString(), g.capacity(), now));
        return true;
    }

    /** No tactical authority. A replacement gun can share an ID or even compare equal to the old stack. */
    record OpenFeed<T>(T hand, String weapon, int capacity, long started) {
        Integer observe(T current, String id, int size, int magazine, boolean chambered, boolean reloading) {
            if (current != hand || !weapon.equals(id) || size != capacity || magazine < 0 || magazine > capacity
                    || chambered && magazine == Integer.MAX_VALUE) return -1;
            if (reloading) return null;
            return magazine + (chambered ? 1 : 0);
        }
    }

    static boolean startReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                       TaczGunAdapter.State state) {
        boolean empty = state.loadedRounds() == 0;
        if (!empty && e.phase.machineGuns.deferReload(level, e, m, p, now, state.loadedRounds())) return false;
        if (!(empty ? TaczGunAdapter.requestReload(p) : TaczGunAdapter.requestTacticalReload(p))) return false;
        if (m.role == Role.MACHINE_GUNNER) e.phase.machineGuns.reloadStarted(m.id);
        m.reloads++;
        m.reloadStarted = now;
        m.reloadWeapon = m.weapon;
        m.beforeReload = state.loadedRounds();
        TacticalTrace.log(level, e, m, "RELOAD_START", "weapon", m.weapon, "rounds", m.beforeReload,
                "empty", empty, "reloads", m.reloads);
        m.aimSince = -1;
        m.burst = 0;
        int window = m.role != Role.MACHINE_GUNNER ? 12 : m.reloads % 3 == 0 ? 600 : 120;
        m.nextShot = Math.max(m.nextShot, now + window);
        return true;
    }

    /**
     * An already independent close gunner has no teammate left to provide a covering reload.
     * This starts the same physical TaCZ reload in place; it grants no cover, rounds or team lease.
     */
    static boolean startIndependentFieldReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!e.arena || m.reloadStarted >= 0) return false;
        var state = TaczGunAdapter.snapshot(p).orElse(null);
        if (!TeamPhaseDirector.ammo(state) || state.loadedRounds() != 0) return false;
        if (!m.fieldReload.service(level, e, m, p, now, state, false)) return false;
        if (m.reloadStarted != now) return m.fieldReload.moving();
        TacticalTrace.log(level, e, m, "INDEPENDENT_FIELD_RELOAD", "weapon", m.weapon, "rounds", 0,
                "capacity", state.capacity(), "pos", p.position());
        return true;
    }

    private static void bolt(ServerLevel level, Encounter e, Encounter.Member m, Pillager p) {
        if (TaczGunAdapter.bolt(p)) TacticalTrace.log(level, e, m, "BOLT", "weapon", m.weapon);
    }

    /** Only an empty field reload or a real bolt cycle. No tactical/cover grant or ammo mutation. */
    static void serviceWounded(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                               TaczGunAdapter.State g) {
        if (!m.wounded.active() || !WoundedCombat.critical(p) || m.needsDraw || m.reloadStarted >= 0
                || g.reloading() || g.bolting() || g.drawCooldownMs() != 0 || !TaczGunAdapter.unlocked(p)
                || !m.movement.canShoot() || !p.getNavigation().isDone() || !TeamPhaseDirector.ammo(g)) return;
        if (g.needsBolt()) bolt(level, e, m, p);
        else if (g.loadedRounds() == 0) startReload(level, e, m, p, now, g);
    }

    static boolean readyWounded(Encounter.Member m, TaczGunAdapter.State gun, boolean sprint, long now) {
        return !sprint && m.movement.canShoot() && m.reloadStarted < 0 && m.aimSince >= 0 && now >= m.nextShot
                && TeamPhaseDirector.operable(m, gun) && gun.aiming() && gun.canFire() && gun.shootCooldownMs() == 0
                && gun.loadedRounds() > 0 && gun.gunId().toString().equals(m.weapon);
    }

    static void fireWoundedRole(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!m.wounded.active() || !WoundedCombat.critical(p) || m.sightAt != now) return;
        fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)),
                m.role == Role.MACHINE_GUNNER ? OrderType.SUPPRESS : OrderType.HOLD, false);
    }

    static void fireWoundedSuppression(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                        long now, Vec3 point) {
        if (!m.wounded.defending() || !OpenProne.active(p) || !WoundedCombat.critical(p)
                || now - m.aimSince < delay(e, m, TacticAdvisor.advise(m.local.primary(now)), true)) return;
        fireSuppression(level, e, m, p, now, OrderType.SUPPRESS, point, false, false, null, true);
    }

    /** Observe completion even when the brain is running or the machine gun is in its long cooldown. */
    static void pollReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (m.reloadStarted >= 0 && (now - m.reloadStarted) % 4 == 0) {
            observedReload(level, e, m, p, now, TaczGunAdapter.snapshot(p).orElse(null));
        }
    }

    static void observedReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, TaczGunAdapter.State state) {
        if (m.reloadStarted < 0) return;
        var feed = e.arena ? e.phase.openFeeds.get(m.id) : null;
        int rounds;
        if (feed != null && feed.started() == m.reloadStarted) {
            Integer sample = state == null ? Integer.valueOf(-1) : feed.observe(p.getMainHandItem(), state.gunId().toString(),
                    state.capacity(), state.magazine(), state.chambered(), state.reloading());
            if (sample == null) return;
            rounds = sample;
        } else {
            if (state != null && state.reloading()) return;
            rounds = state != null && m.reloadWeapon.equals(state.gunId().toString()) ? state.loadedRounds() : -1;
        }
        if (feed != null) e.phase.openFeeds.remove(m.id);
        if (rounds > m.beforeReload) m.fieldReload.replenished();
        TacticalTrace.log(level, e, m, rounds > m.beforeReload ? "RELOAD_DONE" : "RELOAD_INTERRUPTED",
                "weapon", m.reloadWeapon, "rounds", rounds, "started", m.reloadStarted, "observedAfter", now - m.reloadStarted);
        m.reloadStarted = -1;
    }

    enum Outcome { WAIT, END, WARNING, SHOT, LAST_SHOT }

    static boolean suppressing(Encounter e, Encounter.Member m, OrderType order) {
        if (e.withdrawing() || m.role == Role.MACHINE_GUNNER) return true;
        // order is the delivered local order, not the captain's queued transmission.
        if (e.environment.kind() != EnvironmentKind.OPEN && e.directive != null && e.directive.coordinated()
                && order != OrderType.HOLD && e.directive.order() == order) {
            return e.directive.baseOfFireRoles().contains(m.role) && (order == OrderType.SUPPRESS || e.directive.advance());
        }
        return order == OrderType.SUPPRESS
                || order == OrderType.HOLD && m.role == Role.RIFLEMAN && e.profile.suppressionBias() >= .8;
    }

    static int delay(Encounter e, Encounter.Member m, TacticAdvisor.Advice advice, boolean suppress) {
        int delay = m.role.needsWarningShot() ? 24 : suppress ? 7 : advice.cautiousPeek() ? 14 : 10;
        if (!suppress && !m.role.needsWarningShot() && e.profile.caution() >= .8) delay += 3;
        return delay + m.handling().settleBonusTicks();
    }

    static int range(Role role) {
        return switch (role) {
            case SHOTGUNNER -> 12;
            case ASSAULTER -> 21;
            case SNIPER, BOUNTY_HUNTER -> 80;
            default -> 52;
        };
    }

    // A short transition outside direct range is useful during approach, not across the arena.
    private static final boolean SHORT_AREA_FIRE = Boolean.parseBoolean(
            System.getProperty("tacztactical.shortAreaFire", "true"));

    static double shortAreaRange(Role role) {
        return SHORT_AREA_FIRE && ShortRangePolicy.shortGun(role) ? range(role) + 6 : 0;
    }

    static boolean areaAllowed(Role role, boolean warned, boolean directional, double distance) {
        return areaAllowed(role, warned, directional, distance, false);
    }

    /** Close guns' advancing-fire ceiling is not the stationary wounded defender's area envelope. */
    static boolean areaAllowed(Role role, boolean warned, boolean directional, double distance, boolean wounded) {
        if (role == null || role.needsWarningShot() && !warned || !Double.isFinite(distance) || distance <= .2)
            return false;
        if (wounded) return !directional && distance <= 96;
        return ShortRangePolicy.shortGun(role) ? distance <= shortAreaRange(role) : !directional;
    }

    /** Engagement ceilings in blocks. Preserve short guns' envelope; shorten speculative long shots. */
    static int range(Role role, BattleEnvironment environment) {
        if (environment.kind() == EnvironmentKind.OPEN) return range(role);
        boolean close = environment.kind() == EnvironmentKind.CLOSE;
        return switch (role) {
            case SHOTGUNNER, ASSAULTER -> range(role);
            case MACHINE_GUNNER -> close ? 36 : 46;
            case SNIPER, BOUNTY_HUNTER -> close ? 44 : 60;
            case CAPTAIN, RIFLEMAN -> close ? 32 : 42;
        };
    }

    static int burstLimit(Role role, boolean suppress, int maximum) {
        return Math.min(maximum, switch (role) {
            case SNIPER, BOUNTY_HUNTER, SHOTGUNNER -> 1;
            case MACHINE_GUNNER -> 30;
            case ASSAULTER -> 5;
            default -> suppress ? 9 : 3;
        });
    }

    static int burstLimit(Role role, boolean suppress, int maximum, BattleEnvironment env) {
        int cap = env.kind() == EnvironmentKind.CLOSE && role == Role.ASSAULTER && !suppress
                ? Math.min(3, maximum) : maximum;
        return burstLimit(role, suppress, cap);
    }

    static Outcome outcome(TaczGunAdapter.Shot result, int burst, int limit) {
        return switch (result) {
            case SUCCESS -> burst >= limit ? Outcome.LAST_SHOT : Outcome.SHOT;
            case COOL_DOWN -> Outcome.WAIT;
            default -> Outcome.END;
        };
    }

    static boolean crossesAlly(Vec3 start, Vec3 end, AABB box) {
        var safety = box.inflate(.15);
        return safety.contains(start) || safety.contains(end) || safety.clip(start, end).isPresent();
    }

    static boolean lane(ServerLevel level, Encounter e, Pillager p, Vec3 end) {
        return laneFrom(level, e, p, p.getEyePosition(), end);
    }

    static boolean laneFrom(ServerLevel level, Encounter e, Pillager p, Vec3 start, Vec3 end) {
        return laneFrom(level, e, p, start, end, null);
    }

    /** Report the first actual failing check without a second clip or ally sweep. */
    static boolean laneFrom(ServerLevel level, Encounter e, Pillager p, Vec3 start, Vec3 end,
                            java.util.function.Consumer<P0Diagnostics.Lane> trace) {
        if (!Perception.loadedBetween(level, start, end)) {
            if (trace != null) trace.accept(P0Diagnostics.Lane.UNLOADED);
            return false;
        }
        if (level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
                .getType() != HitResult.Type.MISS) {
            if (trace != null) trace.accept(P0Diagnostics.Lane.BLOCK);
            return false;
        }
        for (var id : e.members.keySet()) {
            if (id.equals(p.getUUID())) continue;
            var ally = SquadManager.loaded(level, e, id);
            if (ally != null && crossesAlly(start, end, ally.getBoundingBox())) {
                if (trace != null) trace.accept(P0Diagnostics.Lane.ALLY);
                return false;
            }
        }
        for (var id : e.humans) {
            var ally = ArenaPlayers.loaded(level, id);
            if (ally != null && crossesAlly(start, end, ally.getBoundingBox())) {
                if (trace != null) trace.accept(P0Diagnostics.Lane.ALLY);
                return false;
            }
        }
        if (trace != null) trace.accept(P0Diagnostics.Lane.PASS);
        return true;
    }

    // Arena only; -Dtacztactical.p0.upperTorso=false restores the centre-only control.
    private static final boolean UPPER = Boolean.parseBoolean(System.getProperty("tacztactical.p0.upperTorso", "true"));

    static Vec3 visiblePoint(ServerLevel level, Encounter e, Pillager p, AABB body, double range,
                             java.util.function.Consumer<P0Diagnostics.Lane> trace) {
        var eye = p.getEyePosition();
        return selectVisiblePoint(eye, body, range, e.arena && UPPER, end -> {
            var reason = new P0Diagnostics.Lane[1];
            laneFrom(level, e, p, eye, end, verdict -> reason[0] = verdict);
            return reason[0];
        }, trace);
    }

    /** Caller has just verified personal visibility. Only a physical block permits a second sample. */
    static Vec3 selectVisiblePoint(Vec3 eye, AABB body, double range, boolean allowUpper,
                                   java.util.function.Function<Vec3, P0Diagnostics.Lane> check,
                                   java.util.function.Consumer<P0Diagnostics.Lane> trace) {
        var center = body.getCenter();
        if (!(eye.distanceTo(center) <= range)) {
            if (trace != null) trace.accept(P0Diagnostics.Lane.OUTOFRANGE);
            return null;
        }
        var reason = check.apply(center);
        if (trace != null) trace.accept(reason);
        if (reason == P0Diagnostics.Lane.PASS) return center;
        if (!allowUpper || reason != P0Diagnostics.Lane.BLOCK) return null;
        var upper = center.add(0, body.getYsize() * .22, 0);
        if (!body.contains(upper) || !(eye.distanceTo(upper) <= range)) return null;
        var upperReason = check.apply(upper);
        if (trace != null) trace.accept(upperReason);
        return upperReason == P0Diagnostics.Lane.PASS ? upper : null;
    }

    private static boolean bodyPoint(Encounter e, Encounter.Member m) {
        return e.soloCaptain || e.arena && (e.phase.aimed(m.id) || IndependentSight.useBodyPoint(true, e.playerMode(),
                e.captain == null, e.phase.localRecovery(), m.peek != null, m.role, m.warned));
    }

    /** Acquire a fresh, real sight sample at the peek. A squad report alone never grants fire. */
    static boolean clearShot(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var target = CombatTarget.resolve(level, e);
        if (!Perception.visible(level, e, p, target, range(m.role, e.environment))) return false;
        if (m.sightAt != now || m.sight == null) Perception.scan(level, e, m, p, now);
        if (!target.getUUID().equals(e.target) || m.sight == null || m.sightAt != now) return false;
        e.cover.remember(e.target, CoverCoordinator.point(target.getEyePosition()), now);
        if (e.arena && !e.soloCaptain) e.phase.observe(m, e.target, now);
        if (bodyPoint(e, m)) {
            var point = visiblePoint(level, e, p, target.getBoundingBox(), range(m.role, e.environment), null);
            if (point == null) return false;
            m.sight = point;
            return true;
        }
        return lane(level, e, p, m.sight);
    }

    static void fire(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                     TacticAdvisor.Advice advice, OrderType order, boolean walking) {
        fire(level, e, m, p, now, advice, order, walking, Integer.MAX_VALUE);
    }

    static Outcome fire(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                        TacticAdvisor.Advice advice, OrderType order, boolean walking, int maximum) {
        return fire(level, e, m, p, now, advice, order, walking, maximum, null);
    }

    static Outcome firePersonal(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                PersonalThreat.Sight sight) {
        if (sight == null || sight.tick() != now || !e.phase.mayDefend(level, e, m, p, now, sight)
                || !m.defence.owns(sight, now) || sight.target().getUUID().equals(e.target)) return Outcome.WAIT;
        return fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD,
                false, Integer.MAX_VALUE, sight);
    }

    /** A current sniper assignment replaces only watch authority, never the physical fire transaction. */
    static Outcome fireSniperSecondary(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                       PersonalThreat.Sight sight) {
        if (sight == null || sight.peripheral() || sight.target() == null || sight.point() == null || m.local == null
                || !m.id.equals(p.getUUID()) || !SniperTargeting.stationary(p) || triggerBlocked(e, m, p, false))
            return Outcome.WAIT;
        var target = sight.target();
        var advice = TacticAdvisor.advise(m.local.primary(now));
        int settle = delay(e, m, advice, false);
        return dispatchSecondary(e, m, now, target.getUUID(), sight.tick(), settle,
                () -> TaczGunAdapter.snapshot(p).orElse(null), () -> {
            if (!target.isAlive() || level.getEntity(target.getUUID()) != target) return Outcome.END;
            // The other sniper may have died since the first member computed this tick's matching.
            boolean partner = e.members.values().stream().anyMatch(other -> {
                if (other == m || other.role != Role.SNIPER || other.missingSince >= 0) return false;
                var ally = SquadManager.loaded(level, e, other.id);
                return ally != null && ally.isAlive() && !ally.isNoAi();
            });
            if (!partner) return Outcome.END;
            var enemies = CombatTarget.candidates(level, e);
            if (enemies.size() < 2 || enemies.stream().noneMatch(enemy -> enemy == target)) return Outcome.END;
            // The shared personal path checks ADS, visibility, fresh body point and both lanes again.
            return fire(level, e, m, p, now, advice, OrderType.HOLD, false, Integer.MAX_VALUE, sight);
        });
    }

    static Outcome dispatchSecondary(Encounter e, Encounter.Member m, long now, UUID victim, long sampledAt,
                                     int settle, Supplier<TaczGunAdapter.State> gun, Supplier<Outcome> attempt) {
        if (victim == null || sampledAt != now || victim.equals(e.target) || e.members.containsKey(victim)
                || now < m.nextShot || m.aimSince >= 0 || m.defence.aimSince < 0 || now - m.defence.aimSince < settle
                || !victim.equals(m.sniper.targeting.recommendation(e, now)) || !m.defence.owns(victim, now)
                || !SniperTargeting.free(e, m, now, gun.get())) return Outcome.WAIT;
        return attempt.get();
    }

    private static Outcome fire(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                TacticAdvisor.Advice advice, OrderType order, boolean walking, int maximum,
                                PersonalThreat.Sight personal) {
        Vec3 sight = personal == null ? m.sight : personal.point();
        long sightAt = personal == null ? m.sightAt : personal.tick();
        long aimSince = personal == null ? m.aimSince : m.defence.aimSince;
        boolean peek = maximum != Integer.MAX_VALUE;
        if (walking || triggerBlocked(e, m, p, false)) return Outcome.WAIT;
        if (peek && (walking || !e.cover.knows(e.target, now))) return Outcome.WAIT;
        if ((e.phase.openReloading(m.id) || e.phase.rejoining(m.id)) || !m.movement.canShoot() || p.isSprinting() || sight == null || e.target == null || e.waiting() || e.paused()
                || aimSince < 0 || now < m.nextShot || now - sightAt > 10 || m.needsDraw) return Outcome.WAIT;
        int aimTicks = Math.clamp(now - aimSince, 0, 600);
        boolean suppress = personal == null && !e.phase.aimed(m.id) && suppressing(e, m, order);
        if (aimTicks < delay(e, m, advice, suppress)) return Outcome.WAIT;
        m.nextShot = now + 2;
        if (!service(level, e, m, p, now, false)) return Outcome.END;
        // A swap or attachment change may have increased the delay since the last sample.
        int delay = delay(e, m, advice, suppress);
        if (aimTicks < delay) return Outcome.WAIT;
        var ads = TaczGunAdapter.ads(p);
        m.aiming = ads.aiming();
        if (!suppress && !ads.ready()) {
            // A reload/draw can drop the actual flag while the stance cache still says true.
            // Re-request through TaCZ, never manufacture progress or fire on the repair tick.
            if (!ads.aiming()) m.aiming = TaczGunAdapter.setAiming(p, true);
            if ((aimTicks - delay) % 20 == 0 || !ads.aiming())
                TacticalTrace.log(level, e, m, "AIM_ADS_WAIT", "aimTicks", aimTicks, "aiming", ads.aiming(),
                        "adsProgress", ads.progress(), "aimSpread", ads.aimSpread());
            return Outcome.WAIT;
        }
        if (m.readyAim != aimSince) {
            m.readyAim = aimSince;
            TacticalTrace.log(level, e, m, "AIM_READY", "order", order, "aimTicks", aimTicks, "delay", delay,
                    "targetDist", p.position().distanceTo(sight), "personal", personal != null,
                    "suppress", suppress, "adsReady", ads.ready());
        }
        LivingEntity target = personal == null ? CombatTarget.resolve(level, e) : personal.target();
        if (!Perception.visible(level, e, p, target, range(m.role, e.environment))) return Outcome.END;
        Vec3 point = target.getBoundingBox().getCenter();
        if (personal != null || m.wounded.active() || bodyPoint(e, m)) {
            if (sightAt != now || !target.getBoundingBox().contains(sight)
                    || p.getEyePosition().distanceTo(sight) > range(m.role, e.environment)
                    || !lane(level, e, p, sight)) return Outcome.WAIT;
            point = sight;
        }
        if (personal == null && m.role == Role.MACHINE_GUNNER && !e.phase.aimed(m.id)) {
            // Sweep the latest observed lane instead of following the victim's head every round.
            Vec3 axis = SquadTactics.away(p.position(), m.sight);
            double sweep = Math.sin(m.shots * 0.6) * 1.4;
            if (suppress && MachineGunCoordinator.paired(e, m) && MachineGunCoordinator.free(e, m)) {
                var peers = MachineGunCoordinator.peers(level, e, m, now);
                double split = MachineGunCoordinator.sweep(m.id, sweep, peers);
                if (split != sweep) {
                    var candidate = m.sight.add(axis.z * split, 0, -axis.x * split);
                    if (lane(level, e, p, candidate)) {
                        sweep = split;
                        e.phase.machineGuns.trace(level, e, m, now, "MG_SECTOR", "offset", split);
                    }
                }
                if (!peek && !e.phase.currentPlan(e) && p.distanceToSqr(target) > 64
                        && e.phase.machineGuns.stagger(m.id, target.getUUID(), now, peers)) {
                    m.nextShot = now + 1;
                    e.phase.machineGuns.trace(level, e, m, now, "MG_TURN", "retry", m.nextShot);
                    return Outcome.WAIT;
                }
            }
            point = m.sight.add(axis.z * sweep, 0, -axis.x * sweep);
        }
        Vec3 delta = point.subtract(p.getEyePosition());
        var input = new AccuracyModel.Input(m.role, m.role.defaultWeapon(), delta.length(),
                personal == null ? m.targetSpeed : personal.speed(), aimTicks, personal == null ? m.visibility : personal.visibility(),
                now < m.hurtUntil ? 1 : 0, 1 - SquadTactics.health(p), walking, m.burst, !m.warned);
        var aim = AccuracyModel.sample(input, ThreadLocalRandom.current(), suppress);
        if (!aim.allowLiveRound()) {
            warn(level, p, point, Math.signum(aim.yawDegrees()));
            TacticalTrace.log(level, e, m, "WARNING_SHOT", "live", false, "weapon", m.weapon, "targetDist", delta.length());
            m.warned = true;
            m.nextShot = now + 54;
            relocate(m, now, 22);
            return Outcome.WARNING;
        }
        float yaw = (float) (Math.toDegrees(Math.atan2(-delta.x, delta.z)) + aim.yawDegrees());
        float pitch = (float) Math.clamp(-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()))
                + aim.pitchDegrees(), -90.0, 90.0);
        // Recheck the actual sampled direction, including MG sweep and recoil, before pulling the trigger.
        if (!lane(level, e, p, p.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(delta.length())))) {
            return Outcome.WAIT;
        }
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(pitch);
        var result = TaczGunAdapter.shoot(p, yaw, pitch);
        var outcome = outcome(result, m.burst + 1, burstLimit(m.role, suppress, maximum, e.environment));
        switch (result) {
            case SUCCESS -> {
                if (MachineGunCoordinator.paired(e, m)) e.phase.machineGuns.fired(m.id, target.getUUID(), now);
                if (personal == null && !ShortRangePolicy.shortGun(m.role)) {
                    if (!m.wounded.active())
                        e.shortRange.fired(e, m, target.getUUID(), p.getMainHandItem(), now);
                }
                m.shots++;
                m.burst++;
                m.lastFailure = null;
                Pillager captain = SquadManager.loaded(level, e, e.captain);
                double commandDistance = captain == null ? -1 : Math.sqrt(captain.distanceToSqr(p));
                boolean commandLinked = captain != null && captain.isAlive()
                        && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p));
                TacticalTrace.log(level, e, m, "FIRE", "weapon", m.weapon, "targetDist", delta.length(), "order", order,
                        "suppress", suppress, "result", result, "burst", m.burst, "shots", m.shots, "movement", m.movement,
                        "intent", suppress ? "SUPPRESSIVE" : "AIMED_FIRE", "personal", personal != null,
                        "visibleTarget", true, "aimTicks", aimTicks, "aiming", ads.aiming(),
                        "adsProgress", ads.progress(), "adsReady", ads.ready(), "aimSpread", ads.aimSpread(),
                        "spreadDegrees", aim.spreadDegrees(), "aimErrorDegrees", aim.magnitudeDegrees(),
                        "aimYawDegrees", aim.yawDegrees(), "aimPitchDegrees", aim.pitchDegrees(),
                        "victimAim", TacticalTrace.code(target.getUUID()), "wounded", m.wounded.active(),
                        "aimPoint", point, "upper", e.phase.aimed(m.id) && point.y > target.getBoundingBox().getCenter().y,
                        "walking", walking, "commandLinked", commandLinked, "commandDistance", commandDistance, "pos", p.position());
                if (outcome == Outcome.LAST_SHOT) {
                    m.burst = 0;
                    m.aimSince = -1;
                    m.nextShot = now + (m.role.needsWarningShot() ? 48 : suppress ? 8 : 18);
                    if (m.role.needsWarningShot()) relocate(m, now, 20);
                    else if (!suppress && (m.role == Role.RIFLEMAN || m.role == Role.CAPTAIN)
                            && (advice.reposition() || m.shots % 6 == 0)) relocate(m, now, 14);
                }
            }
            case NEED_BOLT, NO_AMMO, NOT_DRAW, ID_NOT_EXIST, NOT_GUN, INVALID_SHOOTER, UNKNOWN_FAIL -> {
                if (!result.name().equals(m.lastFailure)) {
                    m.lastFailure = result.name();
                    TacticalTrace.log(level, e, m, "SHOT_FAILED", "result", result, "weapon", m.weapon, "targetDist", delta.length());
                }
                switch (result) {
                    case NEED_BOLT -> bolt(level, e, m, p);
                    case NO_AMMO -> service(level, e, m, p, now, false);
                    case NOT_DRAW -> m.needsDraw = true;
                    default -> m.nextShot = now + 40;
                }
            }
            default -> { /* TaCZ still owns cooldown, drawing, cycling, and cancelled shots. */ }
        }
        return outcome;
    }

    private static void relocate(Encounter.Member m, long now, int ticks) {
        m.aimSince = -1;
        m.nextMove = now + 1;
        m.relocateUntil = now + ticks;
    }

    /**
     * Intimidation/suppression, not precision fire: real rounds go toward the last observed eye
     * even without a current sight, with deliberate extra dispersion. Friendly lanes are still protected.
     */
    static Outcome fireSuppression(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                   long now, OrderType order, Vec3 aimPoint, boolean walking) {
        return fireSuppression(level, e, m, p, now, order, aimPoint, walking, false, null, false);
    }

    static Outcome fireDirectional(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                   long now, Vec3 point, boolean walking) {
        if (!ShortRangePolicy.shortGun(m.role)) return Outcome.WAIT;
        return fireSuppression(level, e, m, p, now, OrderType.HOLD, point, walking, true, null, false);
    }

    static Outcome fireCovering(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                CoveringFire.Offer cover) {
        if (cover == null || !m.id.equals(cover.shooter()) || !cover.current(e.target, now)
                || m.wounded.active() || now < m.hurtUntil || m.reloadStarted >= 0) return Outcome.WAIT;
        double distance = p.getEyePosition().distanceTo(cover.report().point());
        int range = range(m.role, e.environment);
        if (!(cover.walking() ? CoveringFire.envelope(m.role, range, distance)
                : CoveringFire.stationaryRange(m.role, range, distance))) return Outcome.WAIT;
        if (cover.walking() && !stride(m, p).advancingTo(cover.report().point())) return Outcome.WAIT;
        return fireSuppression(level, e, m, p, now, OrderType.SUPPRESS, cover.report().point(), cover.walking(), false, cover, false);
    }

    static CoveringFire.Stride stride(Encounter.Member m, Pillager p) {
        return new CoveringFire.Stride(m.movement, p.isSprinting() || m.runGaitActive || m.runTurning,
                !p.getNavigation().isDone() || m.terrain.walkingStep(), new Vec3(p.xo, p.yo, p.zo), p.position());
    }

    static Outcome walkingOutcome(CoveringFire.Offer offer, TaczGunAdapter.Shot result, String weapon,
                                  TaczGunAdapter.State after, int burst, int limit) {
        if (result == TaczGunAdapter.Shot.SUCCESS && !consumed(offer.loaded(), weapon, after)) return Outcome.END;
        return outcome(result, burst, limit);
    }

    static boolean consumed(int before, String weapon, TaczGunAdapter.State after) {
        return before > 0 && TeamPhaseDirector.ammo(after) && after.gunId() != null && after.gunId().toString().equals(weapon)
                && after.loadedRounds() == before - 1;
    }

    static boolean clearDirection(Vec3 report, Vec3 sampled, java.util.function.Predicate<Vec3> lane) {
        return lane.test(report) && lane.test(sampled);
    }

    static boolean triggerBlocked(Encounter e, Encounter.Member m, Pillager p, boolean walkingSuppression) {
        return m.reloadStarted >= 0 || m.fieldReload.moving() || m.peek != null || e.conflict.evacuating(m.id)
                || e.phase.blocksTrigger(m.id, walkingSuppression) || !m.movement.canShoot() || p.isSprinting()
                || !walkingSuppression && (!p.getNavigation().isDone() || p.getDeltaMovement().horizontalDistanceSqr() >= .003);
    }

    private static Outcome fireSuppression(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                           long now, OrderType order, Vec3 aimPoint, boolean walking, boolean directional,
                                           CoveringFire.Offer cover, boolean wounded) {
        if (triggerBlocked(e, m, p, walking)) return Outcome.WAIT;
        if ((e.phase.openReloading(m.id) || e.phase.rejoining(m.id)) || !m.movement.canShoot() || p.isSprinting() || e.target == null || e.waiting() || e.paused()
                || m.aimSince < 0 || now < m.nextShot || m.needsDraw) return Outcome.WAIT;
        if (aimPoint == null) return Outcome.END;
        var start = p.getEyePosition();
        Vec3 delta = aimPoint.subtract(start);
        if (wounded) {
            if (!areaAllowed(m.role, m.warned, directional, delta.length(), true)) return Outcome.END;
        } else if (!areaAllowed(m.role, m.warned, directional, delta.length())) return Outcome.END;
        m.nextShot = now + 2;
        if (!service(level, e, m, p, now, false)) return Outcome.END;
        var aim = AccuracyModel.sampleArea(m.burst, ThreadLocalRandom.current());
        float yaw = (float) (Math.toDegrees(Math.atan2(-delta.x, delta.z)) + aim.yawDegrees());
        float pitch = (float) Math.clamp(-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())) + aim.pitchDegrees(), -90, 90);
        Vec3 end = start.add(Vec3.directionFromRotation(pitch, yaw).scale(Math.max(6, delta.length())));
        if (!clearDirection(aimPoint, end, ray -> laneFrom(level, e, p, start, ray))) return Outcome.WAIT;
        var ads = TaczGunAdapter.ads(p);
        if (wounded && !ads.ready()) return Outcome.WAIT;
        boolean verify = wounded || cover != null;
        var hand = p.getMainHandItem();
        var before = verify ? TaczGunAdapter.snapshot(p).orElse(null) : null;
        if (verify && (!TeamPhaseDirector.operable(m, before) || !before.canFire() || before.shootCooldownMs() != 0
                || !before.aiming() || !before.gunId().toString().equals(m.weapon) || before.loadedRounds() <= 0
                || cover != null && before.loadedRounds() != cover.loaded())) return Outcome.WAIT;
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(pitch);
        var result = TaczGunAdapter.shoot(p, yaw, pitch);
        boolean suppress = true;
        int limit = burstLimit(m.role, suppress, Integer.MAX_VALUE, e.environment);
        int firedBurst = m.burst + 1;
        var after = verify && result == TaczGunAdapter.Shot.SUCCESS ? TaczGunAdapter.snapshot(p).orElse(null) : null;
        if (verify && result == TaczGunAdapter.Shot.SUCCESS) {
            boolean confirmed = hand == p.getMainHandItem() && consumed(before.loadedRounds(), m.weapon, after)
                    && before.capacity() == after.capacity();
            if (wounded) m.wounded.reserve.receipt(now, true, confirmed);
            if (!confirmed) return Outcome.END;
        }
        Outcome outcome = accountArea(m, now, result, limit);
        if (result == TaczGunAdapter.Shot.SUCCESS && (outcome == Outcome.SHOT || outcome == Outcome.LAST_SHOT)) {
            // Area pressure has no confirmed victim UUID: it cannot stagger a direct shot.
            // Recheck after TaCZ callbacks; only a clear, current focus lane counts for local handoff.
            if (cover == null && !wounded && !directional && !ShortRangePolicy.shortGun(m.role) && !e.phase.currentPlan(e)
                    && e.lastSeen != null && ShortRangePolicy.fresh(now, e.seenAt, 20)
                    && aimPoint.distanceToSqr(e.lastSeen.add(0, 1, 0)) <= 1
                    && clearDirection(aimPoint, end, ray -> laneFrom(level, e, p, start, ray)))
                e.shortRange.fired(e, m, e.target, p.getMainHandItem(), now);
            TacticalTrace.log(level, e, m, "FIRE", "weapon", m.weapon, "targetDist", delta.length(), "order", order,
                    "suppress", !directional, "intent", directional ? "DIRECTIONAL_FIRE" : "SUPPRESSIVE",
                    "visibleTarget", "UNCHECKED", "aimSource", cover == null ? "AREA_POINT" : cover.source(), "wounded", wounded,
                    "aiming", ads.aiming(), "adsProgress", ads.progress(), "adsReady", ads.ready(), "aimSpread", ads.aimSpread(),
                    "spreadDegrees", aim.spreadDegrees(), "aimErrorDegrees", aim.magnitudeDegrees(),
                    "aimYawDegrees", aim.yawDegrees(), "aimPitchDegrees", aim.pitchDegrees(),
                    "result", result, "burst", firedBurst, "shots", m.shots, "movement", m.movement,
                    "walking", walking, "aimPoint", aimPoint, "pos", p.position(),
                    "roundsBefore", before == null ? null : before.loadedRounds(),
                    "roundsAfter", after == null ? null : after.loadedRounds());
        }
        return outcome;
    }

    /** Accounting only, after the adapter returns. No ammo mutation or team receipt. */
    static Outcome accountArea(Encounter.Member m, long now, TaczGunAdapter.Shot result, int limit) {
        var outcome = outcome(result, m.burst + 1, limit);
        if (result != TaczGunAdapter.Shot.SUCCESS) return outcome;
        m.shots++;
        m.burst++;
        m.lastFailure = null;
        if (outcome == Outcome.LAST_SHOT) {
            m.burst = 0;
            m.aimSince = -1;
            m.nextShot = Math.max(m.nextShot, now + 8);
        }
        return outcome;
    }
    /** Pure sound and tracer. No projectile can hit a different player, animal or destructible block. */
    private static void warn(ServerLevel level, Pillager p, Vec3 point, double side) {
        Vec3 start = p.getEyePosition();
        Vec3 away = SquadTactics.away(start, point);
        Vec3 end = point.add(away.z * 2 * side, 0.6, -away.x * 2 * side);
        level.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 4F, 0.65F);
        level.sendParticles(ParticleTypes.FLASH, start.x, start.y, start.z, 1, 0, 0, 0, 0);
        for (int i = 1; i <= 12; i++) {
            Vec3 step = start.lerp(end, i / 12.0);
            level.sendParticles(ParticleTypes.CRIT, step.x, step.y, step.z, 2, 0.05, 0.05, 0.05, 0.01);
        }
        level.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 10, 0.15, 0.15, 0.15, 0.04);
    }
}
