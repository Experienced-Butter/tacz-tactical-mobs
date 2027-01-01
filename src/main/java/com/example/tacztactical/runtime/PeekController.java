package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.core.cover.PeekCycle.Action;
import com.example.tacztactical.core.cover.PeekCycle.Phase;
import com.example.tacztactical.core.cover.PeekCycle.Signal;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Single-owner movement and trigger gate. A null state means travelling to hide, never HIDDEN. */
final class PeekController {
    /** Below six blocks there is no time for out-and-back cover dancing; aim or move directly. */
    static final double CLOSE_COVER_BREAK = 6.0;
    final Assignment assignment;
    private final UUID target;
    private final long assignedAt;
    private final OrderType issued;
    private final BattleEnvironment environment;
    private final Foot hide;
    private Peek peek; // The hide is reserved; the firing window is only committed during a sortie.
    private Point lastEye;
    private Status status;
    private PeekCycle.State state;
    private boolean releaseOnReturn;
    private int failures;
    private long centeringSince = -1, unreadySince = -1, blockedSince = -1;

    PeekController(Assignment assignment, UUID target, Point eye, long now, OrderType issued) {
        this(assignment, target, eye, now, issued, BattleEnvironment.of(EnvironmentKind.OPEN));
    }

    PeekController(Assignment assignment, UUID target, Point eye, long now, OrderType issued, BattleEnvironment environment) {
        this.assignment = assignment;
        this.environment = environment;
        this.target = target;
        this.lastEye = eye;
        this.assignedAt = now;
        this.issued = issued;
        hide = assignment.cover().hide();
        peek = assignment.peek().orElse(null);
        status = assignment.status();
    }

    /** Approaching the hide or using it as a relay is not a peek cycle. */
    Phase animationPhase() {
        return state == null || assignment.member().purpose() == Purpose.RELAY ? null : state.phase();
    }

    Side animationSide() {
        Phase phase = animationPhase();
        return peek != null && (phase == Phase.PEEK_OUT || phase == Phase.EXPOSED) ? peek.side() : null;
    }

    void trace(ServerLevel level, Encounter e, Encounter.Member m, String event, Object reason) {
        if (!TacticalTrace.enabled()) return;
        Pillager p = SquadManager.loaded(level, e, m.id);
        Pillager captain = SquadManager.loaded(level, e, e.captain);
        double commandDistance = p == null || captain == null ? -1 : Math.sqrt(captain.distanceToSqr(p));
        boolean commandLinked = p != null && captain != null && captain.isAlive()
                && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p));
        TacticalTrace.log(level, e, m, event, "cover", assignment.cover().id(), "order", issued,
                "purpose", assignment.member().purpose(), "status", status, "hide", CoverField.center(hide),
                "peek", peek == null ? null : CoverField.center(peek.feet()), "stance", peek == null ? null : peek.stance(),
                "side", peek == null ? null : peek.side(), "reason", reason, "threats", e.cover.threats.size(),
                "pos", p == null ? null : p.position(), "aiming", m.aiming, "sprinting", p != null && p.isSprinting(),
                "commandLinked", commandLinked, "commandDistance", commandDistance,
                "shot", m.shots, "burst", state == null ? 0 : state.shots(),
                "maxShots", state == null ? 0 : state.budget().maxShots());
    }

    private void consume(ServerLevel level, Encounter e, Encounter.Member m, PeekCycle.Step step) {
        state = step.state();
        for (var event : step.events()) trace(level, e, m, event.name(), step.reason());
    }

    private static void cease(Encounter.Member m, Pillager p) {
        m.aimSince = -1;
        m.burst = 0;
        GunnerBrain.stance(m, p, false, false);
    }

    void cancel(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String reason, boolean danger) {
        if (danger && state != null) {
            consume(level, e, m, PeekCycle.tick(state, now,
                    new PeekCycle.Input(false, false, false, false, false, true, true, Status.SAFE)));
        }
        trace(level, e, m, "PEEK_CANCEL", reason);
        trace(level, e, m, "COVER_REPLAN", reason);
        cease(m, p);
        if (danger) m.terrain.reset(); // HazardSensor has already dispatched its own vanilla path.
        else GunnerBrain.stop(m, p);
        CoverCoordinator.release(level, e, m, false, reason);
        m.peek = null;
        m.nextMove = now;
        e.cover.replan();
    }

    private void avoid(Encounter.Member m, long now) {
        m.avoidCover = assignment.cover().id();
        m.avoidUntil = now + 40;
    }

    static final double ARRIVAL_RADIUS = .32;

    static boolean arrived(Vec3 pos, Foot f) {
        return Math.floor(pos.x) == f.x() && Math.floor(pos.z) == f.z() && Math.abs(pos.y - f.y()) <= .2
                && pos.subtract(CoverField.center(f)).horizontalDistanceSqr() <= ARRIVAL_RADIUS * ARRIVAL_RADIUS;
    }

    /** A grid-centre ray is not a witness for the actor's actual position, even within the arrival radius. */
    static boolean protectedAt(Field field, Vec3 pos, Stance stance, List<Point> enemies) {
        return protectionCheck(field, pos, stance, enemies) == Protection.COVERED;
    }

    enum Protection { COVERED, NO_THREAT, HEAD_CLEAR, HEAD_UNKNOWN, TORSO_CLEAR, TORSO_UNKNOWN }

    /** Report the first failed ray, without tracing any rays that the boolean gate would skip. */
    static Protection protectionCheck(Field field, Vec3 pos, Stance stance, List<Point> enemies) {
        if (enemies.isEmpty()) return Protection.NO_THREAT;
        var eye = new Point(pos.x, pos.y + stance.eyeHeight, pos.z);
        var torso = new Point(pos.x, pos.y + stance.torsoHeight, pos.z);
        for (var enemy : enemies) {
            var head = CoverTactics.ray(field, eye, enemy);
            if (head != Sight.BLOCKED) return head == Sight.CLEAR ? Protection.HEAD_CLEAR : Protection.HEAD_UNKNOWN;
            var body = CoverTactics.ray(field, torso, enemy);
            if (body != Sight.BLOCKED) return body == Sight.CLEAR ? Protection.TORSO_CLEAR : Protection.TORSO_UNKNOWN;
        }
        return Protection.COVERED;
    }

    enum FiringPoint { PASS, NOT_ARRIVED, NO_THREAT, OUT_OF_RANGE, UNKNOWN_RAY, PRIMARY_BLOCKED, EXCESS_EXPOSURE }

    static boolean atFiringPoint(Field field, Vec3 pos, Peek peek, Role role, List<Point> enemies) {
        return firingPointCheck(field, pos, peek, role, enemies) == FiringPoint.PASS;
    }

    static FiringPoint firingPointCheck(Field field, Vec3 pos, Peek peek, Role role, List<Point> enemies) {
        return firingPointCheck(field, pos, peek, role, enemies, BattleEnvironment.of(EnvironmentKind.OPEN));
    }

    static boolean atFiringPoint(Field field, Vec3 pos, Peek peek, Role role, List<Point> enemies, BattleEnvironment env) {
        return firingPointCheck(field, pos, peek, role, enemies, env) == FiringPoint.PASS;
    }

    static FiringPoint firingPointCheck(Field field, Vec3 pos, Peek peek, Role role, List<Point> enemies, BattleEnvironment env) {
        if (!arrived(pos, peek.feet())) return FiringPoint.NOT_ARRIVED;
        if (enemies.isEmpty()) return FiringPoint.NO_THREAT;
        if (!CoverCoordinator.inRange(role, pos, enemies.getFirst(), env)) return FiringPoint.OUT_OF_RANGE;
        return checkRays(field, pos, peek, enemies);
    }

    /** Supported, single-step sortie only. Stop at the first legal shoulder instead of walking
     * across an already open line to a grid centre. This is NOT arrival for navigation or cover. */
    static FiringPoint shoulder(Field field, Vec3 pos, Foot hide, Peek peek, List<Point> enemies, double range) {
        if (!TeamExposureDirector.singleStep(hide, peek)) return FiringPoint.NOT_ARRIVED;
        if (!arrived(pos, peek.feet())) {
            Vec3 out = CoverField.center(peek.feet());
            Vec3 axis = out.subtract(CoverField.center(hide));
            Vec3 remaining = out.subtract(pos);
            double along = remaining.dot(axis);
            if (!(along >= 0 && along <= .60 && Math.abs(remaining.y) <= .2
                    && remaining.subtract(axis.scale(along)).horizontalDistanceSqr() <= .04))
                return FiringPoint.NOT_ARRIVED;
        }
        if (enemies.isEmpty()) return FiringPoint.NO_THREAT;
        Point primary = enemies.getFirst();
        if (!(pos.add(0, peek.stance().eyeHeight, 0).distanceTo(new Vec3(primary.x(), primary.y(), primary.z())) <= range))
            return FiringPoint.OUT_OF_RANGE;
        return checkRays(field, pos, peek, enemies);
    }

    private static FiringPoint checkRays(Field field, Vec3 pos, Peek peek, List<Point> enemies) {
        var eye = new Point(pos.x, pos.y + peek.stance().eyeHeight, pos.z);
        var torso = new Point(pos.x, pos.y + peek.stance().torsoHeight, pos.z);
        int exposure = 0;
        for (int i = 0; i < enemies.size(); i++) {
            Sight head = CoverTactics.ray(field, eye, enemies.get(i));
            Sight body = CoverTactics.ray(field, torso, enemies.get(i));
            if (head == Sight.UNKNOWN || body == Sight.UNKNOWN) return FiringPoint.UNKNOWN_RAY;
            if (i == 0 && head != Sight.CLEAR) return FiringPoint.PRIMARY_BLOCKED;
            if (head == Sight.CLEAR || body == Sight.CLEAR) exposure++;
        }
        return exposure <= peek.exposure() ? FiringPoint.PASS : FiringPoint.EXCESS_EXPOSURE;
    }

    static boolean settled(boolean navigationDone, Vec3 velocity) {
        return navigationDone && velocity.horizontalDistanceSqr() < .0001;
    }

    static boolean closeQuarters(Vec3 position, Point eye) {
        double dx = position.x - eye.x(), dz = position.z - eye.z();
        return dx * dx + dz * dz <= CLOSE_COVER_BREAK * CLOSE_COVER_BREAK;
    }

    boolean stalled(long now, boolean ready, boolean servicing) {
        if (ready || servicing) unreadySince = -1;
        else if (unreadySince < 0) unreadySince = now;
        return unreadySince >= 0 && now - unreadySince >= 120;
    }

    /** Count a continuous correction attempt, not time spent away from the hide. */
    boolean centeringExpired(long now, boolean nearHide, boolean atHide) {
        if (!nearHide || atHide || assignment.member().purpose() == Purpose.RELAY
                || state != null && (state.phase() == Phase.PEEK_OUT || state.phase() == Phase.EXPOSED)) {
            centeringSince = -1;
            return false;
        }
        if (centeringSince < 0) centeringSince = now;
        return now - centeringSince >= 40;
    }

    private static void move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Foot f, MovementState speed) {
        Vec3 goal = CoverField.center(f);
        m.terrain.move(level, e, m, p, goal, speed);
        // TerrainWalker parks on entry into the exact block. Finish centring inside that already vetted cell.
        if (p.getBlockX() == f.x() && p.getBlockZ() == f.z() && p.getBlockY() == f.y()) {
            double remaining = p.position().subtract(goal).horizontalDistance();
            double correction = Math.min(MovementState.WALK.speedMultiplier(), Math.max(.04, remaining * 1.5));
            p.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, correction);
        }
    }

    /** Don't leave a stationary specialist parked at the invalidated hide while waiting for a new order. */
    private void evacuate(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                          CoverField field, List<Point> threats) {
        Foot best = null;
        double score = -1;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Foot foot = new Foot(p.getBlockX() + d.getStepX(), p.getBlockY(), p.getBlockZ() + d.getStepZ());
            if (foot.equals(hide) || !field.walkable(foot)) continue;
            double distance = Double.POSITIVE_INFINITY;
            for (var enemy : threats) distance = Math.min(distance, CoverCoordinator.range(foot, enemy));
            if (distance > score) { score = distance; best = foot; }
        }
        if (best != null) {
            move(level, e, m, p, best, MovementState.RUN);
            m.nextMove = now + 10;
        }
    }

    static boolean corridor(Field field, Foot hide, Peek peek, List<Point> enemies) {
        return corridor(field, hide, peek, enemies, CoverTactics.assess(field, hide, enemies));
    }

    private static boolean corridor(Field field, Foot hide, Peek peek, List<Point> enemies, Assessment check) {
        if (check.status() != Status.SAFE) return false;
        Foot end = peek.feet();
        int dx = end.x() - hide.x(), dz = end.z() - hide.z();
        Face face = check.face().orElseThrow();
        int sign = peek.side() == Side.LEFT ? 1 : -1;
        if (Integer.signum(dx) != sign * face.dz() || Integer.signum(dz) != -sign * face.dx()) return false;
        if (!field.walkable(end) || Math.abs(dx) + Math.abs(dz) == 2
                && !field.walkable(new Foot(hide.x() + dx / 2, hide.y(), hide.z() + dz / 2))) return false;
        if (peek.stance() == Stance.PRONE) {
            for (var enemy : enemies) {
                if (CoverTactics.ray(field, hide.at(Stance.PRONE.eyeHeight), enemy) != Sight.BLOCKED
                        || CoverTactics.ray(field, hide.at(Stance.PRONE.torsoHeight), enemy) != Sight.BLOCKED) return false;
            }
        }
        return CoverTactics.ray(field, end.at(peek.stance().eyeHeight), enemies.getFirst()) == Sight.CLEAR;
    }

    /** A flank and an aggressive hold both authorize the same forward leg. A station or
     * advance gets a chance to finish its sortie before yielding to a relay. */
    boolean orderConflict(OrderType order, boolean push) {
        if (assignment.member().role() != Role.ASSAULTER) return false;
        return order == OrderType.SCOUT || assignment.member().purpose() == Purpose.RELAY
                && order != OrderType.FLANK && !(order == OrderType.HOLD && push);
    }

    /** Legacy pure-controller call: no advance-permit gate was present in that contract. */
    boolean orderConflict(Encounter e, OrderType order, boolean push, long now, boolean linked) {
        return orderConflict(e, order, push, now, linked, true);
    }

    boolean orderConflict(Encounter e, OrderType order, boolean push, long now, boolean linked, boolean mayAdvance) {
        if (!mayAdvance) return false; // The cover exposure is the only movement left to this fire supporter.
        if (environment.kind() == EnvironmentKind.OPEN) return orderConflict(order, push);
        var member = assignment.member();
        if (now < e.holdUntil) return state == null;
        if (e.awaitingDirective(now, linked)) return false; // Finish the current action; no new assignments in transit.
        var directive = e.directiveFor(now, linked);
        var desired = CoverCoordinator.purpose(member.role(), order, CoverCoordinator.range(member.feet(), lastEye),
                push, environment, directive);
        if (desired == null) return true;
        if (member.purpose() == Purpose.STATION) {
            if (desired == null) return true;
            if (CoverCoordinator.sweeping(e, member.role(), directive)) return true;
            // Once the muzzle is leaving cover, finish this short exposure before acting on a new
            // movement role. Withdrawals/critical health and lost targets are still handled above.
            return state == null && desired != Purpose.STATION;
        }
        // A completed advance is already a safe firing position. Never abort its sortie to stand still.
        return state == null && desired != member.purpose();
    }

    /** No firing-lane predicate here: the hide itself has already passed assess(). */
    String approachFailure(long now, boolean known, boolean change) {
        if (!known) return "target_lost";
        if (change) return "new_order";
        return now - assignedAt >= 100 ? "approach_unavailable" : null;
    }

    boolean windowExpired(long now, boolean available) {
        if (available) blockedSince = -1;
        else if (blockedSince < 0) blockedSince = now;
        return blockedSince >= 0 && now - blockedSince >= 30;
    }

    private int lateralSteps(Foot f) {
        return Math.abs(f.x() - hide.x()) + Math.abs(f.z() - hide.z());
    }

    /** Re-evaluate both sides, lane continuity and every reported threat. Preserve the
     * current endpoint on a tie, but never keep a higher-exposure or out-of-range option. */
    Peek hiddenPeek(Field field, Vec3 pos, List<Point> enemies, boolean noProne) {
        Member member = assignment.member();
        if (member.purpose() == Purpose.RELAY || !arrived(pos, hide)
                || !protectedAt(field, pos, Stance.STANDING, enemies)) return null;
        boolean spread = member.acceptSpread() && !noProne && protectedAt(field, pos, Stance.PRONE, enemies);
        Peek best = null;
        for (var option : CoverTactics.peeks(field, hide, enemies, member.role(), spread)) {
            if (!CoverCoordinator.inRange(member.role(), CoverField.center(option.feet()), enemies.getFirst(), environment)) continue;
            if (best == null) best = option;
            if (option.exposure() != best.exposure() || lateralSteps(option.feet()) != lateralSteps(best.feet())) break;
            if (option.feet().equals(peek.feet()) && option.side() == peek.side() && option.stance() == peek.stance()) return option;
        }
        return best;
    }

    boolean committedWindow(Field field, List<Point> enemies, Assessment check) {
        return peek != null && corridor(field, hide, peek, enemies, check)
                && atFiringPoint(field, CoverField.center(peek.feet()), peek, assignment.member().role(), enemies, environment);
    }

    /** Do not churn on one moving target, or retry an interrupted sortie indefinitely. */
    boolean retryExhausted(int shots, PeekCycle.Reason reason, boolean lostWindow) {
        if (shots > 0) failures = 0;
        else if (lostWindow) return ++failures >= 3;
        else if (reason == PeekCycle.Reason.STALLED || reason == PeekCycle.Reason.TIMEOUT) return ++failures >= 2;
        return false;
    }

    static PeekCycle.Step advance(PeekCycle.State state, long now, PeekCycle.Input input, Signal signal,
                                  boolean quickReady, boolean blindSuppress) {
        boolean quick = state.phase() == Phase.EXPOSED && quickReady && blindSuppress;
        var gates = new PeekCycle.Input(input.atHide(), input.atPeek(), input.ready() || quick,
                input.targetKnown(), input.clearShot(), input.cancel(), input.danger(), input.status());
        return PeekCycle.event(state, now, gates, signal, PeekCycle.RUNTIME_OUT_TICKS, PeekCycle.RUNTIME_STALL_TICKS);
    }

    /** True consumes this brain tick, even when a shot or cancellation has just ended the order. */
    boolean tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                 TacticAdvisor.Advice advice, OrderType order, boolean linked) {
        var arena = SquadManager.get(level).arena;
        if (e.withdrawing() || SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH
                || !arena.terrainCovers(p.position()) || order == OrderType.WITHDRAW_REAR || order == OrderType.WITHDRAW_TEAM) {
            cancel(level, e, m, p, now, "withdraw_or_outside", false);
            return false;
        }
        boolean known = target.equals(e.target) && e.cover.knows(target, now);
        var enemies = e.cover.threats;
        if (known) lastEye = enemies.getFirst();
        var field = new CoverField(level, arena.terrain());
        var check = CoverTactics.assess(field, hide, enemies);
        // With no reports, finish only an existing retreat to walkable ground; never invent a threat or aim.
        boolean blindReturn = enemies.isEmpty() && state != null && field.walkable(hide);
        if (!blindReturn) status = check.status();
        if (enemies.isEmpty() && state == null) {
            cancel(level, e, m, p, now, "target_lost", false);
            return false;
        }
        // At knife range two squads must not orbit opposite sides of one trunk or hide indefinitely.
        // Only cancel while approaching/hidden: a committed sortie finishes, then becomes direct fire.
        if (known && (state == null || state.phase() == Phase.HIDDEN) && closeQuarters(p.position(), lastEye)) {
            avoid(m, now);
            m.coverAfter = now + 30;
            cancel(level, e, m, p, now, "close_quarters", false);
            return false;
        }
        if (!CoverTactics.allows(m.role, status, assignment.member().purpose())) {
            if (state != null) consume(level, e, m, PeekCycle.event(state, now,
                    new PeekCycle.Input(false, false, false, known, false, true, false, status), Signal.COMPROMISED));
            else trace(level, e, m, "COVER_COMPROMISED", check.reason());
            avoid(m, now);
            cancel(level, e, m, p, now, check.reason().name(), false);
            if (!e.phase.localRecovery()) evacuate(level, e, m, p, now, field, enemies);
            return true;
        }
        boolean relay = assignment.member().purpose() == Purpose.RELAY;
        boolean nearHide = arrived(p.position(), hide);
        // Travel and withdrawal are standing. Prone protection is checked afresh before posing.
        boolean atHide = nearHide && (blindReturn || !relay && protectedAt(field, p.position(), Stance.STANDING, enemies));
        if (centeringExpired(now, nearHide, atHide)) {
            avoid(m, now);
            cancel(level, e, m, p, now, "hide_exposed", false);
            return true;
        }
        boolean push = m.advancePermit && CoverCoordinator.pushes(e, m.role, advice, linked, now);
        boolean change = orderConflict(e, order, push, now, linked, m.advancePermit);
        if (state == null) {
            String failure = approachFailure(now, known, change);
            if (failure != null) {
                if (now - assignedAt >= 100) avoid(m, now);
                cancel(level, e, m, p, now, failure, false);
                return false;
            }
            cease(m, p);
            if (relay && p.getBlockX() == hide.x() && p.getBlockZ() == hide.z() && Math.abs(p.getY() - hide.y()) < .5) {
                trace(level, e, m, "RELAY", "consumed");
                avoid(m, now);
                m.coverAfter = now + 12;
                CoverCoordinator.release(level, e, m, false, "relay_consumed");
                m.peek = null;
                m.nextMove = now;
                return false; // Issue the ordinary forward/flank leg this very tick, never a peek or hold.
            }
            if (!atHide || relay) {
                move(level, e, m, p, hide, MovementState.RUN);
                return true;
            }
            GunnerBrain.stop(m, p);
            state = PeekCycle.hidden(now, PeekCycle.Budget.forRole(m.role, FireControl.suppressing(e, m, order)));
        }
        boolean hidden = state.phase() == Phase.HIDDEN;
        boolean back = state.phase() == Phase.WITHDRAW;
        boolean returningAfterFire = back && state.shots() > 0;
        boolean suppress = FireControl.suppressing(e, m, order);
        if (hidden && !state.budget().equals(PeekCycle.Budget.forRole(m.role, suppress))) {
            state = PeekCycle.hidden(now, PeekCycle.Budget.forRole(m.role, suppress));
        }
        releaseOnReturn |= !known || change;
        if (hidden && atHide && !releaseOnReturn && now >= m.hurtUntil) {
            if (now < m.peekHoldUntil) {
                if (blockedSince < 0) trace(level, e, m, "PEEK_HESITATE", m.peekHoldUntil);
                cease(m, p);
                GunnerBrain.stop(m, p);
                unreadySince = -1;
                return true; // Near misses lower the willingness to expose; more pressure waits longer.
            }
            Peek next = hiddenPeek(field, p.position(), enemies, m.noProne);
            boolean firstWait = blockedSince < 0;
            if (windowExpired(now, next != null)) {
                avoid(m, now);
                cancel(level, e, m, p, now, "window_timeout", false);
                return true;
            }
            if (next == null) {
                if (firstWait) trace(level, e, m, "PEEK_WAIT", "no_window");
                cease(m, p);
                GunnerBrain.stop(m, p);
                unreadySince = -1;
                if (Math.floorMod(now + m.slot, 10) == 0) FireControl.service(level, e, m, p, now, true);
                return true;
            }
            boolean switched = !next.feet().equals(peek.feet()) || next.side() != peek.side() || next.stance() != peek.stance();
            if (next.stance() != peek.stance()) {
                m.aimSince = -1;
                state = PeekCycle.hidden(now, state.budget());
            }
            peek = next;
            if (switched) trace(level, e, m, "PEEK_REFRESH", "same_hide");
        }
        // Losing a lane mid-sortie means retreat, not forfeiting a still-safe hide.
        boolean outside = !hidden && !back;
        boolean canSuppress = known && lastEye != null && !m.role.needsWarningShot();
        boolean pinned = outside && now < m.peekHoldUntil;
        // Once the first suppressive round has left the muzzle, finish at least a two-round
        // pressure burst even if the moving target changes the original geometric window.
        boolean finishSuppressivePair = outside && state.phase() == Phase.EXPOSED && state.shots() > 0
                && state.shots() < 2 && known && !releaseOnReturn && !pinned && now >= m.hurtUntil;
        boolean rawAtPeek = outside && known && atFiringPoint(field, p.position(), peek, m.role, enemies, environment);
        boolean lostWindow = outside && known && !committedWindow(field, enemies, check)
                && !(canSuppress && rawAtPeek) && !finishSuppressivePair;
        boolean atPeek = outside && known && !lostWindow && (rawAtPeek || finishSuppressivePair);
        boolean prone = peek.stance() == Stance.PRONE;
        Signal signal = pinned ? Signal.SUPPRESSED : !known ? Signal.TARGET_LOST : releaseOnReturn || lostWindow ? Signal.CANCEL
                : now < m.hurtUntil ? (now < m.relocateUntil ? Signal.SUPPRESSED : Signal.INJURED) : Signal.TICK;
        boolean ready = false, clear = false, blindSuppress = false, quickReady = false;
        if (!hidden || signal != Signal.TICK || !atHide) unreadySince = -1;
        if (!back && signal == Signal.TICK && (!hidden || atHide)) {
            if (atPeek || hidden && atHide) GunnerBrain.stop(m, p);
            var point = new Vec3(lastEye.x(), lastEye.y(), lastEye.z());
            p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
            if (hidden && atHide && (m.aimSince < 0 || Math.floorMod(now + m.slot, 10) == 0)) {
                FireControl.service(level, e, m, p, now, true);
            }
            GunnerBrain.stance(m, p, true, prone);
            var gun = TaczGunAdapter.snapshot(p).orElse(null);
            boolean busy = gun == null || m.needsDraw || gun.reloading() || gun.bolting() || gun.needsBolt()
                    || gun.drawCooldownMs() > 0 || gun.loadedRounds() == 0;
            boolean posed = gun != null && gun.aiming() && gun.prone() == prone && m.aiming && m.prone == prone;
            if (!hidden && busy) signal = Signal.BURST_END;
            if (hidden && prone && !busy && !posed && now - state.sinceTick() >= 10) {
                m.noProne = true;
                cease(m, p); // Try a standing window at this hide on the next tick.
                return true;
            }
            if (hidden && (busy || !posed)) m.aimSince = -1;
            if (hidden && atHide && !busy && posed && m.aimSince < 0) {
                m.aimSince = now;
                TacticalTrace.log(level, e, m, "AIM_WAIT", "order", order, "targetDist", p.position().distanceTo(point),
                        "prone", prone, "stationary", true, "cover", assignment.cover().id());
            }
            ready = (hidden ? atHide : atPeek) && settled(p.getNavigation().isDone(), p.getDeltaMovement())
                    && !busy && posed && gun.canFire() && !p.isSprinting() && now >= m.nextShot && now >= m.relocateUntil
                    && m.aimSince >= 0 && now - m.aimSince >= FireControl.delay(e, m, advice, suppress);
            // Intimidation does not wait for a marksman's settle: once the muzzle is physically
            // out and the gun can fire, start the pressure burst. Visible targets may upgrade to
            // aimed fire on later shots; hidden ones keep distributing suppressive fire.
            quickReady = atPeek && state.phase() == Phase.EXPOSED && posed && !busy && gun.canFire()
                    && !p.isSprinting() && now >= m.nextShot && now >= m.relocateUntil && now >= m.hurtUntil
                    && settled(p.getNavigation().isDone(), p.getDeltaMovement());
            if (quickReady && m.aimSince < 0) m.aimSince = now; // immediate pressure does not wait for settle clock
            // Do not stand in the open merely watching. If a just-exposed muzzle cannot start
            // any suppressive fire almost immediately, retract at once instead of spectating.
            if (!hidden && state.phase() == Phase.EXPOSED && state.shots() == 0
                    && now - state.sinceTick() >= 2 && !quickReady) signal = Signal.CANCEL;
            boolean servicing = now < m.nextShot || now < m.relocateUntil || m.needsDraw
                    || gun != null && (gun.reloading() || gun.bolting() || gun.drawCooldownMs() > 0);
            if (hidden && atHide && stalled(now, ready, servicing)) {
                avoid(m, now);
                m.coverAfter = now + 40;
                cancel(level, e, m, p, now, "gun_unready", false);
                return true;
            }
            if (atPeek && state.phase() == Phase.EXPOSED) {
                if (ready) {
                    clear = FireControl.clearShot(level, e, m, p, now);
                    if (!clear && canSuppress) { blindSuppress = true; clear = true; }
                } else if (quickReady && canSuppress) {
                    blindSuppress = true;
                    clear = true;
                }
            }
        }
        var input = new PeekCycle.Input(atHide, atPeek, ready, known, clear, releaseOnReturn, false, status);
        if (blindSuppress && !FireControl.lane(level, e, p, new Vec3(lastEye.x(), lastEye.y(), lastEye.z()))) {
            signal = Signal.CANCEL;
        }
        var step = advance(state, now, input, signal, quickReady, blindSuppress);
        consume(level, e, m, step);
        if (step.action() == Action.FIRE) {
            boolean walking = !p.getNavigation().isDone() || p.getDeltaMovement().horizontalDistanceSqr() >= .003;
            Vec3 lastPoint = new Vec3(lastEye.x(), lastEye.y(), lastEye.z());
            var result = blindSuppress
                    ? FireControl.fireSuppression(level, e, m, p, now, order, lastPoint, false)
                    : FireControl.fire(level, e, m, p, now, advice, order, walking, state.budget().maxShots());
            if (result == FireControl.Outcome.WAIT) return true;
            step = result == FireControl.Outcome.SHOT || result == FireControl.Outcome.LAST_SHOT
                    ? PeekCycle.shot(state, now, result == FireControl.Outcome.LAST_SHOT)
                    : PeekCycle.event(state, now, input, Signal.BURST_END);
            consume(level, e, m, step);
        }
        switch (step.action()) {
            case MOVE_OUT -> {
                // Keep the already-settled aim clock, but never crawl out prone: machine gunners
                // stand at the knee and keep the gun ready for the short physical step.
                GunnerBrain.stance(m, p, true, false);
                move(level, e, m, p, peek.feet(), MovementState.WALK);
            }
            case MOVE_BACK -> {
                if (step.events().contains(Event.PEEK_RETREAT) && retryExhausted(state.shots(), step.reason(), lostWindow)) {
                    releaseOnReturn = true;
                    avoid(m, now);
                }
                cease(m, p);
                move(level, e, m, p, hide, MovementState.RUN);
            }
            case HOLD -> {
                GunnerBrain.stop(m, p);
                if (state.phase() == Phase.HIDDEN) {
                    if (signal != Signal.TICK) cease(m, p);
                    boolean relayNext = returningAfterFire && m.advancePermit && CoverCoordinator.purpose(m.role, order,
                            CoverCoordinator.range(hide, lastEye), push, environment, e.directiveFor(now, linked)) == Purpose.RELAY;
                    boolean advanced = returningAfterFire && assignment.member().purpose() == Purpose.ADVANCE;
                    if (releaseOnReturn || advanced || relayNext) {
                        cancel(level, e, m, p, now, releaseOnReturn ? "invalidated" : relayNext ? "relay_next" : "advance_complete", false);
                    }
                }
            }
            case REPLAN -> {
                avoid(m, now);
                cancel(level, e, m, p, now, step.reason().name(), false);
            }
            case FIRE -> throw new IllegalStateException("Unconsumed peek permit");
        }
        return true;
    }
}
