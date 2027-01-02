package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;

import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.Candidate;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.OpenReloadMode;
import com.example.tacztactical.core.team.OpenReloadPolicy;
import com.example.tacztactical.core.team.OpenReloadRejoinPolicy;
import com.example.tacztactical.core.team.OpenReloadRejoinContinuation;
import com.example.tacztactical.core.team.OpenReloadPolicy.HardCover;
import com.example.tacztactical.core.team.OpenReloadPolicy.Lease;
import com.example.tacztactical.core.team.OpenReloadPolicy.XZ;
import com.example.tacztactical.core.team.RecoveryDeparturePolicy;
import com.example.tacztactical.core.team.RecoveryProbeBudget;
import com.example.tacztactical.core.team.RecoveryDetourPolicy;
import com.example.tacztactical.core.team.RecoveryDetourPolicy.Failure;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose;
import com.example.tacztactical.core.team.RecoveryProbeAudit;
import com.example.tacztactical.core.team.RecoveryProbeAudit.Fixed;
import com.example.tacztactical.core.team.RecoverySearchWindow;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamPhasePlanner;
import com.example.tacztactical.core.team.TeamPhaseValidity;
import com.example.tacztactical.core.team.ExposureOfferPolicy;
import com.example.tacztactical.core.team.TeamReadinessPolicy;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import com.example.tacztactical.runtime.P0Diagnostics.Lane;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Consumer;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.*;

/** Arena only. One ordinary lease; the existing conflict director is the sole emergency owner. */
final class TeamPhaseDirector {
    private static final int FRESH = 12, START_WAIT = 5, SHOT_TTL = ExposureOfferPolicy.SHOT_TTL;
    private static final EngagementBand MISSING = new EngagementBand(1, 1);
    private TeamPhasePlan plan;
    private final TeamReadinessPolicy preparation = new TeamReadinessPolicy();
    private final TeamReadinessPolicy understudy = new TeamReadinessPolicy();
    private final RecoveryManeuverPolicy recoveryMove = new RecoveryManeuverPolicy();
    private record RecoveryRoute(Member member, Origin origin, Candidate cover, Destination dest,
                                 double exposure, double score, String weapon, Purpose purpose, Vec3 start,
                                 Path detour, Double defaultExposure, Failure fallback, boolean directDeparture) {
        int limit(RecoveryManeuverPolicy.Lease lease) {
            return detour != null && origin != Origin.EXPOSED ? 0 : RecoveryManeuverPolicy.exposureLimit(lease);
        }
    }
    private final RecoveryProbeBudget probeBudget = new RecoveryProbeBudget();
    private final RecoverySearchWindow extendedWindow = new RecoverySearchWindow();
    private long lastRecoveryScanTrace = -1;
    private RecoveryRoute recoveryRoute;
    private Progress recoveryProgress;
    private int exposedTicks;
    private long recoveryEnded = -1;
    private UUID reliefArrival, reliefFocus;
    private long reliefUntil = -1;
    private long prepareAborted = -1;
    private final HoldReview review = new HoldReview();
    private UUID issuer, focus, noFireFocus;
    private final OverwatchOpportunity opportunity = new OverwatchOpportunity();
    private boolean managed, emergency, recovering, recoveryReload;
    private long retryAt, reloadClaim = -1;
    private final Set<UUID> evading = new HashSet<>();
    private final Map<UUID, Candidate> reserved = new HashMap<>();
    private final Map<UUID, EngagementBand> bands = new HashMap<>();
    private final Map<UUID, Long> shots = new HashMap<>();
    private static final OpenReloadMode.Startup OPEN_STARTUP = OpenReloadMode.readStartup(System::getProperty);
    private static final boolean WALK = OPEN_STARTUP == OpenReloadMode.Startup.WALK_OPT_IN;
    private static final boolean SUCCESSOR = WALK && Boolean.getBoolean("tacztactical.openReloadRejoinSuccessor");
    private OpenReloadPolicy open;
    private final Map<UUID, ItemStack> shotHands = new HashMap<>();
    private record ReloadWatch(Lease lease, ItemStack hand, OpenReloadPolicy.Gun before,
                               OpenReloadRejoinPolicy.XZ start, OpenReloadRejoinPolicy.XZ threat, double weaponRange) {}
    private final Map<UUID, ReloadWatch> watches = new HashMap<>();
    // Member-local physical receipt only: no command, plan, lease or movement survives disband here.
    final Map<UUID, FireControl.OpenFeed<ItemStack>> openFeeds = new HashMap<>();
    private final Map<UUID, ItemStack> awaitingRearm = new HashMap<>();
    private long moveTick = -1;
    private static final class Rejoin {
        OpenReloadRejoinContinuation successor;
        boolean resumed;
        final UUID command, member, focus;
        final long request;
        final OpenReloadRejoinPolicy.XZ start, threat;
        final ItemStack hand;
        final String weapon;
        final double beforeLoaded;
        final double weaponRange;
        final long started;
        OpenReloadRejoinPolicy.XZ last;
        double travelled;
        long moveTick = -1;
        boolean logged;
        Rejoin(UUID command, long request, UUID member, UUID focus, OpenReloadRejoinPolicy.XZ start,
               OpenReloadRejoinPolicy.XZ threat, ItemStack hand, String weapon, double beforeLoaded,
               double weaponRange, long started) {
            this.command = command; this.request = request; this.member = member; this.focus = focus;
            this.start = start; this.threat = threat; this.weaponRange = weaponRange; this.started = started;
            this.hand = hand; this.weapon = weapon; this.beforeLoaded = beforeLoaded;
            this.last = start;
        }
    }
    private Rejoin rejoin;
    private final Map<UUID, RejoinCover> coverShots = new HashMap<>();
    private int openCursor;
    private final OpenShots openShots = new OpenShots();
    private final Map<UUID, Progress> moving = new HashMap<>();
    private final Map<UUID, String> weapons = new HashMap<>();
    private final Map<UUID, TeamExposureDirector.Observation> personal = new HashMap<>();
    private final Map<UUID, TeamExposureDirector.Burst> aimedBursts = new HashMap<>();
    private TeamExposureDirector exposure;
    // Diagnostics only. Never consulted for an order, retry, lease, target or shot.
    private long attempts, lastReportedAttempt;
    private int probeCursor;
    private P0Diagnostics.Stamp lastTrace;
    // Kept until the end of the lease, including after release. A spent sortie never becomes a fixed gun.
    private UUID extra;
    // Only formal movement can carry an earlier recovery receipt from its measured departure.
    private record Progress(double remaining, long tick, Foot departure) {}
    private record Leg(Path path, int eta, double length) {}

    boolean localRecovery() { return recovering && !emergency && plan == null && preparation.order() == null
            && recoveryMove.active() == null; }
    private final StalledFocusRecovery stalledFocus = new StalledFocusRecovery();
    private final LeaderlessAdvance longGuns = new LeaderlessAdvance();
    private final SupportStation station = new SupportStation();
    final MachineGunCoordinator machineGuns = new MachineGunCoordinator();
    private final CoveringFire coveringFire = new CoveringFire();
    private final NoPlanWindow noPlan = new NoPlanWindow();
    private long refusedAt = -1;
    private OpeningWindow opening;

    // A rejected fire plan can authorise one movement-only scout, never a fire receipt.
    // Its actual lease lives in ForwardHold; a new focus/issuer cannot borrow the refusal.
    record OpeningWindow(UUID captain, UUID focus, long refused) {
        boolean allows(UUID issuer, UUID target, long now, boolean free, boolean occupied,
                       double distance, double range) {
            return free && !occupied && captain != null && captain.equals(issuer) && focus != null
                    && focus.equals(target) && refused >= 0 && now >= refused && now - refused <= 20
                    && Double.isFinite(distance) && range > 0 && distance > range;
        }
    }

    boolean canOpen(Encounter e, Encounter.Member m, long now, double distance, double range) {
        if (opening == null || !e.arena || e.playerMode() || e.rival == null || !managed || !localRecovery()
                || e.target == null || !e.target.equals(noFireFocus) || e.captain == null
                || !e.members.containsKey(e.captain) || !com.example.tacztactical.core.team.ShortRangePolicy.shortGun(m.role))
            return false;
        boolean free = !e.awaitingDirective(now, true) && now >= e.threatUntil && !e.reactingToFirstContact(now)
                && !e.withdrawing() && !e.paused() && !e.waiting() && exposure == null && rejoin == null
                && understudy.order() == null && (open == null || open.active() == null)
                && !evading.contains(m.id) && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id)
                && !m.defence.checkingSide(now) && !pinned(m, now) && now >= m.hurtUntil && !m.wounded.active();
        return opening.allows(e.captain, e.target, now, free,
                e.members.values().stream().anyMatch(a -> e.shortRange.forwardAssigned(a, now)), distance, range);
    }

    boolean canSearchAlternate(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        boolean free = localRecovery() && (e.captain == null || e.target != null && e.target.equals(noFireFocus))
                && !e.withdrawing() && !e.reactingToFirstContact(now) && now >= e.threatUntil
                && exposure == null && rejoin == null && understudy.order() == null && evading.isEmpty()
                && (open == null || open.active() == null)
                && e.members.values().stream().noneMatch(a -> a.role != Role.SNIPER && (a.peek != null || a.reloadStarted >= 0));
        if (!stalledFocus.probe(e.target, m.id, e.shots(), free, now) || busyRecovery(m, now)) return false;
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!ready(m, p, g, now) || g.loadedRounds() == 0 || m.role.needsWarningShot() && !m.warned) return false;
        boolean autonomous = e.captain == null;
        var lanes = autonomous && TacticalTrace.enabled() ? new Lanes() : null;
        boolean clear = direct(level, e, m, p, lanes == null ? null : lanes::direct);
        boolean area = !clear && pressure(level, e, m, p, now, lanes == null ? null : lanes::area) != null;
        boolean search = IndependentSight.canRetarget(autonomous, clear, area);
        if (lanes != null) TacticalTrace.log(level, e, m, "ARENA_LOCAL_LANE", "focus", TacticalTrace.code(e.target),
                "direct", lanes.direct, "center", lanes.center, "upper", lanes.upper, "area", lanes.area,
                "search", search, "rounds", g.loadedRounds(), "range", FireControl.range(m.role, e.environment));
        return search;
    }
    boolean canPeek(UUID id) { return localRecovery() && !station.owns(id) && !evading.contains(id) && !exposing(id); }
    boolean currentPlan(Encounter e) { return plan != null && issuer.equals(e.captain) && focus.equals(e.target); }
    private Assignment order(UUID id) { return plan == null ? null : plan.assignments().get(id.toString()); }
    boolean aimed(UUID id) { var a = order(id); return !openReloading(id) && !rejoining(id) && a != null
            && (a.duty() == AIMED_FIRE || exposing(id)); }
    boolean exposing(UUID id) { return exposure != null && exposure.id.equals(id); }
    TeamExposureDirector sortie(UUID id) { return exposing(id) ? exposure : null; }

    void observe(Encounter.Member m, UUID focus, long now) {
        if (focus != null && m.sight != null && m.sightAt == now)
            personal.put(m.id, new TeamExposureDirector.Observation(focus, m.sight, now));
    }

    private void handOff(ServerLevel level, Encounter e, String reason) {
        if (exposure == null) return;
        exposure.release(level, e, level.getGameTime(), reason);
        exposure = null;
    }

    // No continuously measured hostile behaviour, active guns, suppression effect or pursuit yet.
    // In particular neither zero damage nor a successful trigger pull is evidence of suppression.
    static Optional<TeamPhasePlan> decide(String captain, long now, Posture posture, boolean pinned,
                                          List<Member> members, boolean observed) {
        return decision(captain, now, posture, pinned, members, observed).plan();
    }

    record Decision(TeamPhasePlanner.Status status, String reason, Optional<TeamPhasePlan> plan) {}

    static Decision decision(String captain, long now, Posture posture, boolean pinned,
                             List<Member> members, boolean observed) {
        if (captain == null) return new Decision(null, "NO_COMMANDER", Optional.empty());
        if (!observed) return new Decision(null, "NO_REPORT", Optional.empty());
        if (members.stream().noneMatch(m -> m.id().equals(captain) && m.role() == Role.CAPTAIN))
            return new Decision(null, "NO_COMMANDER", Optional.empty());
        if (members.stream().anyMatch(Member::closeConflict)) return new Decision(null, "CQB", Optional.empty());
        var snapshot = new TeamSnapshot(now, true, posture, pinned, members,
                new Window(true, -1, -1, -1, false), Optional.empty(), Feint.DISABLED);
        var result = TeamPhasePlanner.planDirectHold(snapshot);
        var accepted = result.plan().filter(p -> p.phase() == HOLD_FIRE || p.phase() == LIMITED_ADVANCE);
        return new Decision(result.status(), result.plan().isPresent() && accepted.isEmpty()
                ? "UNSUPPORTED_PHASE" : result.status().name(), accepted);
    }

    static boolean current(TeamPhasePlan plan, long now, UUID issuer, UUID captain, UUID focus, UUID target,
                           Set<UUID> linked) {
        return TeamPhaseValidity.check(plan, now, issuer, captain, focus, target, linked) == TeamPhaseValidity.CURRENT;
    }

    static boolean fired(FireControl.Outcome result) {
        return result == FireControl.Outcome.SHOT || result == FireControl.Outcome.LAST_SHOT;
    }

    static boolean supports(Assignment gun, Assignment mover, long issued, Long shot, long now, boolean usable) {
        return usable && gun != null && gun.duty() == SUPPRESS && mover.duty() == MOVE
                && gun.sector().equals(mover.sector()) && shot != null && shot >= issued && shot <= now
                && now - shot <= SHOT_TTL;
    }

    static boolean reloadAllowed(Assignment a, boolean recovery, boolean empty, boolean hard,
                                 boolean busy, boolean retainedFire) {
        return hard && !busy && (recovery ? empty && a == null : a != null && a.duty() == RELOAD && retainedFire);
    }

    private static Foot foot(Pillager p) { return new Foot(p.getBlockX(), p.getBlockY(), p.getBlockZ()); }
    private static double distance(Vec3 from, Point eye) { return Math.hypot(from.x - eye.x(), from.z - eye.z()); }
    private static boolean safe(CoverField field, Foot f, List<Point> threats) {
        return !threats.isEmpty() && field.walkable(f)
                && CoverTactics.assess(field, f, threats).status() == CoverTactics.Status.SAFE;
    }
    private static boolean protectedHere(CoverField field, Pillager p, List<Point> threats) {
        return safe(field, foot(p), threats)
                && PeekController.protectedAt(field, p.position(), CoverTactics.Stance.STANDING, threats);
    }
    static boolean fit(Pillager p) { return SquadTactics.health(p) > WithdrawalPolicy.CRITICAL_HEALTH; }

    void detachWounded(ServerLevel level, Encounter e, Encounter.Member m, Pillager p) {
        if (station.owns(m.id)) station.release(level, e, level.getGameTime(), "wounded");
        longGuns.release(m, p, false);
        if (exposing(m.id)) handOff(level, e, "wounded");
        if (order(m.id) != null || openReloading(m.id) || rejoining(m.id)) end(level, e, "wounded");
        // Do not clear openFeeds: observation of TaCZ's physical reload outlives its tactical lease.
    }
    static boolean pinned(Encounter.Member m, long now) {
        return now < m.peekHoldUntil || m.nearMissStress >= MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD;
    }
    static boolean ammo(TaczGunAdapter.State g) {
        return g != null && g.capacity() > 0 && g.magazine() >= 0 && g.magazine() <= g.capacity()
                && g.loadedRounds() >= 0 && g.loadedRounds() <= (long) g.capacity() + 1;
    }
    static boolean operable(Encounter.Member m, TaczGunAdapter.State g) {
        return ammo(g) && !m.needsDraw && !g.reloading() && !g.bolting() && !g.needsBolt() && g.drawCooldownMs() <= 0;
    }
    static boolean ready(Encounter.Member m, Pillager p, TaczGunAdapter.State g, long now) {
        return operable(m, g) && fit(p) && g.canFire() && !p.isSprinting() && g.shootCooldownMs() <= 0
                && now >= m.nextShot && now >= m.relocateUntil;
    }
    private static Gun sample(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                              TaczGunAdapter.State g) {
        if (!ammo(g)) return new Gun(MISSING, 0, 0, false, false, false, false);
        if (!g.gunId().toString().equals(m.weapon) || !raised(m, g) || !still(m, p)) m.aimSince = -1;
        FireControl.observeLoadout(level, e, m, g);
        var band = EngagementBand.estimate(m.role, Perception.classify(g.gunId().toString()), m.handling(),
                g.capacity(), FireControl.range(m.role, e.environment));
        boolean servicing = g.reloading() || m.fieldReload.moving();
        return new Gun(band, g.loadedRounds(), g.capacity(), !servicing && ready(m, p, g, now), m.role.needsWarningShot() && !m.warned,
                servicing, !servicing && operable(m, g) && g.magazine() < g.capacity() && m.reloadStarted < 0);
    }

    /** Suppression is a point from perception memory. Never resolve a hidden body for this lane. */
    private static Vec3 pressure(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        return pressure(level, e, m, p, now, null);
    }
    private static Vec3 pressure(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                                 Consumer<Lane> trace) {
        var seen = e.cover.observed(e.target, now, FRESH);
        if (seen == null || m.role.needsWarningShot() && !m.warned) {
            if (trace != null) trace.accept(seen == null ? Lane.STALE : Lane.WARNING);
            return null;
        }
        var end = new Vec3(seen.x(), seen.y(), seen.z());
        double d = p.getEyePosition().distanceTo(end);
        if (!(d > .2 && d <= FireControl.range(m.role, e.environment))) {
            if (trace != null) trace.accept(Lane.OUTOFRANGE);
            return null;
        }
        return FireControl.laneFrom(level, e, p, p.getEyePosition(), end, trace) ? end : null;
    }
    private static boolean direct(ServerLevel level, Encounter e, Encounter.Member m, Pillager p) {
        return direct(level, e, m, p, null);
    }
    private static boolean direct(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Consumer<Lane> trace) {
        var enemy = CombatTarget.resolve(level, e);
        double range = FireControl.range(m.role, e.environment);
        if (!Perception.visible(level, e, p, enemy, range)) {
            // Disambiguate the existing negative result; never retry LOS or read a hidden body point.
            if (trace != null) trace.accept(!CombatTarget.valid(level, e, p, enemy) ? Lane.NO_TARGET
                    : enemy.isInvisible() ? Lane.NOLOS : p.distanceToSqr(enemy) > range * range ? Lane.OUTOFRANGE
                    : !Perception.loadedBetween(level, p.position(), enemy.position()) ? Lane.UNLOADED : Lane.NOLOS);
            return false;
        }
        return FireControl.visiblePoint(level, e, p, enemy.getBoundingBox(), range, trace) != null;
    }

    /** Local, write-only sinks for the real checks. Their values never feed Contact. */
    private static final class Lanes {
        Lane direct = Lane.NOT_SAMPLED, area = Lane.NOT_SAMPLED, center = Lane.NOT_SAMPLED, upper = Lane.NOT_SAMPLED;
        void direct(Lane lane) {
            if (direct == Lane.NOT_SAMPLED) center = lane;
            else upper = lane;
            direct = lane;
        }
        void area(Lane lane) { area = lane; }
    }
    private record Reading(Gun gun, P0Diagnostics.Readiness state, String reasons, boolean hardCover) {}

    private static Reading reading(Encounter e, Encounter.Member m, Pillager p, long now, TaczGunAdapter.State g,
                                   Gun gun, Lanes lanes, boolean hardCover) {
        int delay = g == null || m.local == null ? -1 : FireControl.delay(e, m, TacticAdvisor.advise(m.local.primary(now)), false);
        var pose = new P0Diagnostics.Pose(m.aiming, m.prone, PeekController.settled(p.getNavigation().isDone(),
                p.getDeltaMovement()), m.movement.canShoot(), P0Diagnostics.age(now, m.aimSince), delay);
        var state = new P0Diagnostics.Readiness(g, g == null && p.getMainHandItem().isEmpty(), ammo(g),
                m.role.needsWarningShot() && !m.warned, m.needsDraw, p.isSprinting(), fit(p),
                Math.max(0, m.nextShot - now), Math.max(0, m.relocateUntil - now), pose, lanes.direct, lanes.area);
        return new Reading(gun, state, state.reasons(), hardCover);
    }

    private final CommandGapTrace commandGapTrace = new CommandGapTrace();

    private void traceDecision(ServerLevel level, Encounter e, long now, String reason, Decision result,
                               int linked, Map<UUID, Reading> rows) {
        if (!TacticalTrace.enabled()) return;
        boolean gate = result == null;
        var draft = gate ? null : result.plan().orElse(null);
        var report = e.cover.reportInfo(e.target, now);
        var key = new StringBuilder(report.source()).append(':').append(linked);
        int ready = 0, live = 0;
        if (!gate) for (var member : e.members.values()) {
            var row = rows.get(member.id);
            key.append('/').append(member.id).append(':');
            if (row == null) { key.append("UNLOADED"); continue; }
            if (row.gun() != null && row.gun().ready()) ready++;
            if (row.gun() != null && row.gun().live()) live++;
            key.append(row.gun() != null ? "LINKED" : evading.contains(member.id) ? "EVADING" : "OUT_OF_COMMAND")
                    .append(':').append(row.reasons());
        }
        String evidence = key.toString();
        if (draft == null && lastTrace != null && !lastTrace.due(now, e.target, e.captain, reason, evidence, gate)) return;
        lastTrace = new P0Diagnostics.Stamp(now, e.target, e.captain, reason, evidence);
        String decisionKey = e.code() + ":" + now;
        TacticalTrace.log(level, e, null, "TEAM_DECISION_TRACE", "decisionKey", decisionKey,
                "planKey", draft == null ? null : decisionKey, "plan", draft == null ? null : draft.issuedAt(),
                "stage", gate ? "GATE" : "DECIDE", "status", gate || result.status() == null ? "NOT_RUN" : result.status(),
                "reason", reason, "attempted", !gate, "attempts", attempts, "attemptDelta", attempts - lastReportedAttempt,
                "issuer", TacticalTrace.code(e.captain), "focus", e.playerMode() && e.target != null ? "PLAYER" : TacticalTrace.code(e.target),
                "focusAge", report.age(), "reportSource", report.source(), "reportAge", report.age(),
                "members", e.members.size(), "linked", linked, "readyCount", gate ? null : ready, "liveCount", gate ? null : live,
                "activeFireCount", gate ? null : draft == null ? 0 : draft.assignments().values().stream().filter(Assignment::activeFire).count(),
                "floor", draft == null ? 1 : draft.minimumFire(), "preparing", 0);
        lastReportedAttempt = attempts;
        // GATE has no planner rows. Observe resources, never run lane/cover probes or create a plan here.
        if (commandGapTrace.sample(e.arena, gate, reason, now)) {
            for (var m : e.members.values()) {
                var actor = SquadManager.loaded(level, e, m.id);
                var gun = actor == null ? null : TaczGunAdapter.snapshot(actor).orElse(null);
                Integer rounds = gun == null ? null : gun.loadedRounds();
                Boolean healthy = actor == null ? null : fit(actor);
                TacticalTrace.log(level, e, m, "TEAM_COMMAND_GAP", "decisionKey", decisionKey,
                        "reason", reason, "health", actor == null ? null : actor.getHealth(),
                        "maxHealth", actor == null ? null : actor.getMaxHealth(), "fit", healthy,
                        "gunId", gun == null ? null : gun.gunId(), "rounds", rounds,
                        "reload", gun == null ? null : gun.reloading(), "canFire", gun == null ? null : gun.canFire(),
                        "resource", CommandGapTrace.resource(healthy, rounds, gun != null && gun.reloading()),
                        "direct", Lane.NOT_SAMPLED, "area", Lane.NOT_SAMPLED);
            }
        }
        if (gate) return;
        // At most two skipped, loaded guns per emitted frame. Never scan, refresh or use these in the plan.
        var skipped = rows.entrySet().stream().filter(v -> v.getValue().gun() != null && !v.getValue().gun().live()
                && v.getValue().gun().rounds() > 0).map(Map.Entry::getKey).toList();
        var probes = new HashMap<UUID, Lanes>();
        for (int i = 0; i < Math.min(2, skipped.size()); i++) {
            UUID id = skipped.get(Math.floorMod(probeCursor++, skipped.size()));
            var p = SquadManager.loaded(level, e, id);
            if (p == null) continue;
            var probe = new Lanes();
            direct(level, e, e.members.get(id), p, probe::direct);
            pressure(level, e, e.members.get(id), p, now, probe::area);
            probes.put(id, probe);
        }
        for (var m : e.members.values()) {
            var row = rows.get(m.id);
            if (row == null) {
                TacticalTrace.log(level, e, m, "TEAM_MEMBER_READINESS", "decisionKey", decisionKey,
                        "plan", draft == null ? null : draft.issuedAt(), "link", "UNAVAILABLE", "reasons", "UNAVAILABLE",
                        "direct", Lane.NOT_SAMPLED, "area", Lane.NOT_SAMPLED);
                continue;
            }
            var s = row.state();
            var g = s.gun();
            var pose = s.pose();
            var probe = probes.get(m.id);
            var own = personal.get(m.id);
            var assignment = draft == null ? null : draft.assignments().get(m.id.toString());
            TacticalTrace.log(level, e, m, "TEAM_MEMBER_READINESS", "decisionKey", decisionKey,
                    "plan", draft == null ? null : draft.issuedAt(), "draftDuty", assignment == null ? null : assignment.duty(),
                    "link", row.gun() != null ? "LINKED" : evading.contains(m.id) ? "EVADING" : "OUT_OF_COMMAND",
                    "gunId", g == null ? null : g.gunId(), "rounds", g == null ? null : g.loadedRounds(),
                    "capacity", g == null ? null : g.capacity(), "warning", s.warning(), "reload", g == null ? null : g.reloading(),
                    "draw", s.needsDraw(), "drawMs", g == null ? null : g.drawCooldownMs(), "bolt", g == null ? null : g.bolting(),
                    "needsBolt", g == null ? null : g.needsBolt(), "sprint", s.sprint(), "cooldownMs", g == null ? null : g.shootCooldownMs(),
                    "nextShot", s.nextShot(), "relocate", s.relocate(), "canFire", g == null ? null : g.canFire(),
                    "aiming", g == null ? null : g.aiming(), "requestedAim", pose.requested(), "aimAge", pose.age(),
                    "delay", pose.delay(), "settled", pose.settled(g), "still", pose.still(), "movement", m.movement,
                    "prone", g == null ? null : g.prone(), "fit", s.fit(), "hardCover", row.gun() == null ? null : row.hardCover(),
                    "ready", row.gun() == null ? null : row.gun().ready(), "live", row.gun() == null ? null : row.gun().live(),
                    "ownAge", own == null ? -1 : P0Diagnostics.age(now, own.tick()), "direct", s.direct(), "area", s.area(),
                    "probeDirect", probe == null ? Lane.NOT_SAMPLED : probe.direct, "probeArea", probe == null ? Lane.NOT_SAMPLED : probe.area,
                    "reasons", row.reasons());
        }
    }

    // Flat, short, dry legs only. Include the initial support wait, turn windup and acceleration.
    static int eta(double blocks) { return RecoveryDetourPolicy.eta(blocks); }

    // Preferred geometry (also used for ranking); not the validity test for a reserved route.
    static boolean stillForward(EngagementBand band, double here, double remaining, boolean underway) {
        return (underway || here > band.outer()) && remaining >= band.ideal()
                && (underway || remaining < here) && !FocusPolicy.immediateThreat(remaining);
    }

    static boolean safeForward(double here, double remaining, boolean underway) {
        return Double.isFinite(here) && Double.isFinite(remaining) && (underway || remaining < here)
                && !FocusPolicy.immediateThreat(remaining);
    }

    static double positionBonus(EngagementBand band, double here, double remaining) {
        return (stillForward(band, here, remaining, false) ? .25 : 0)
                + Math.clamp(Math.abs(here - band.ideal()) - Math.abs(remaining - band.ideal()), -5, 5) * .5;
    }
    private static Leg leg(ServerLevel level, Encounter e, Pillager p, CoverField field, Candidate candidate,
                           Point eye, long now) {
        // Formal advances never use recovery's extended zero-exposure ceiling.
        var path = leg(level, e, p, field, candidate, eye, now, Purpose.FORWARD);
        return path != null && path.eta() <= RecoveryManeuverPolicy.MAX_ETA ? path : null;
    }
    private static Leg leg(ServerLevel level, Encounter e, Pillager p, CoverField field, Candidate candidate,
                           Point eye, long now, Purpose purpose) {
        return leg(level, e, p, field, candidate, eye, now, purpose, null);
    }
    private static Leg leg(ServerLevel level, Encounter e, Pillager p, CoverField field, Candidate candidate,
                           Point eye, long now, Purpose purpose, Path detour) {
        return checkedLeg(level, e, p, field, candidate, eye, now, purpose, detour).leg();
    }
    private record LegCheck(Leg leg, Failure failure, Fixed fixed) {
        static LegCheck reject(Failure reason) { return new LegCheck(null, reason, null); }
        static LegCheck fixed(Fixed reason) { return new LegCheck(null, Failure.FIXED, reason); }
    }
    private static LegCheck checkedLeg(ServerLevel level, Encounter e, Pillager p, CoverField field, Candidate candidate,
                                       Point eye, long now, Purpose purpose, Path detour) {
        Foot f = candidate.hide();
        if (!safe(field, f, e.cover.threats)) return LegCheck.fixed(Fixed.COVER);
        if (!SquadManager.get(level).occupancy.free(e.id, p.getUUID(), candidate.id(), f, now))
            return LegCheck.fixed(Fixed.RESERVATION);
        var end = new BlockPos(f.x(), f.y(), f.z());
        if (f.y() != p.getBlockY()) return LegCheck.fixed(Fixed.HEIGHT);
        if (!level.noCollision(p, p.getBoundingBox().move(CoverField.center(f).subtract(p.position()))))
            return LegCheck.fixed(Fixed.COLLISION);
        for (var id : e.members.keySet()) {
            var ally = SquadManager.loaded(level, e, id);
            if (ally != null && ally != p && foot(ally).equals(f)) return LegCheck.fixed(Fixed.ALLY);
        }
        var path = detour != null ? detour : p.getNavigation().createPath(end, 0);
        if (path == null || path.isDone() || !path.canReach() || path.getNodeCount() == 0
                || !end.equals(path.getNodePos(path.getNodeCount() - 1))) return LegCheck.reject(Failure.INCOMPLETE);
        double length = 0;
        Vec3 prev = p.position();
        double min = CoverCoordinator.range(f, eye);
        // A side step can end farther away than its first node. Formal advances keep the original floor.
        if (purpose == Purpose.REPOSITION || purpose == Purpose.SEEK_COVER) min = Math.min(min, distance(prev, eye) - .5);
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var b = path.getNodePos(i);
            var step = new Foot(b.getX(), b.getY(), b.getZ());
            if (b.getY() != f.y() || !field.walkable(step) || !HazardSensor.cool(level, b)
                    || CoverCoordinator.range(step, eye) + .01 < min
                    || detour != null && !SquadManager.get(level).occupancy.free(e.id, p.getUUID(), null, step, now)) {
                var failure = RecoveryDetourPolicy.nodeFailure(foot(p), f, step);
                return failure == Failure.FIXED ? LegCheck.fixed(step.equals(f) ? Fixed.END_NODE : Fixed.START_NODE)
                        : LegCheck.reject(failure);
            }
            for (var threat : e.cover.threats) if (CoverCoordinator.range(step, threat) < 4)
                return LegCheck.fixed(Fixed.THREAT); // never retry a near-threat failure
            Vec3 next = CoverField.center(step);
            length += prev.distanceTo(next);
            prev = next;
        }
        return new LegCheck(new Leg(path, eta(length), length), null, null);
    }

    /** A route hint only. No hypothetical position enters Contact, covered(), or an actual firing order. */
    private static boolean reliefWindow(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                        CoverField field, Foot hide, Point seen, long now) {
        var report = new Vec3(seen.x(), seen.y(), seen.z());
        int range = FireControl.range(m.role, e.environment);
        var base = CoverField.center(hide);
        if (base.add(0, p.getEyeHeight(), 0).distanceTo(report) > range + 1
                || FireControl.burstLimit(m.role, true, 6) < 2) return false;
        for (var peek : CoverTactics.peeks(field, hide, e.cover.threats, m.role, false)) {
            if (!TeamExposureDirector.singleStep(hide, peek)) continue;
            var out = peek.feet();
            var exit = CoverField.center(out);
            var eye = exit.add(0, p.getEyeHeight(), 0);
            if (eye.distanceTo(report) > range || !PeekController.corridor(field, hide, peek, e.cover.threats)
                    || !PeekController.atFiringPoint(field, exit, peek, m.role, e.cover.threats, e.environment)
                    || !HazardSensor.cool(level, new BlockPos(out.x(), out.y(), out.z()))
                    || !SquadManager.get(level).occupancy.free(e.id, m.id, null, out, now)
                    || !level.noCollision(p, p.getBoundingBox().move(base.subtract(p.position())).expandTowards(exit.subtract(base))))
                continue;
            if (FireControl.laneFrom(level, e, p, eye, report)
                    && TeamExposureDirector.approachCheck(field, base, out, e.cover.threats)
                    == PeekController.Protection.COVERED) return true;
        }
        return false;
    }

    private static Map<Route, Destination> forward(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
            TerrainMap map, CoverField field, int[] segments, Point eye, Gun gun, long now, Map<UUID, Candidate> choices) {
        double here = distance(p.position(), eye);
        if (!gun.live() || m.role.defaultWeapon() == WeaponCategory.CLOSE
                || now < m.hurtUntil || pinned(m, now) || SquadTactics.health(p) <= MovementThreatPolicy.LOW_HEALTH)
            return Map.of();
        var costs = CoverField.dryCosts(map, foot(p), true);
        for (int i = 0; i < costs.length; i++) if (costs[i] > 6) costs[i] = -1;
        var screen = m.role != Role.CAPTAIN ? null : CaptainScreen.capture(level, e, m, p,
                new Vec3(eye.x(), eye.y(), eye.z()), true, now);
        int attempts = 0;
        Candidate fallback = null;
        Destination fallbackLeg = null;
        int bestRank = -1;
        for (var c : field.candidates(e.cover.threats, costs, segments, Set.of())) {
            double remaining = CoverCoordinator.range(c.hide(), eye);
            if (remaining >= here - .5 || !safeForward(here, remaining, false)
                    || c.hide().equals(foot(p)) || choices.values().stream().anyMatch(o -> o.id().equals(c.id())
                    || o.hide().equals(c.hide()))) continue;
            if (++attempts > 4) break;
            var path = leg(level, e, p, field, c, eye, now);
            if (path == null) continue;
            boolean window = gun.rounds() >= 6 && reliefWindow(level, e, m, p, field, c.hide(), eye, now);
            int rank = screen == null ? 2 : screen.rank(CoverField.center(c.hide()), path.path());
            // Prefer a screened route, then a working firing window, then the full doctrine gap.
            int priority = (rank > 0 ? 4 : 0) + (window ? 2 : 0) + (rank == 2 ? 1 : 0);
            if (priority > bestRank) {
                bestRank = priority;
                fallback = c;
                fallbackLeg = new Destination(c.hide(), remaining, path.eta(), true, window);
                if (window && rank == 2) break;
            }
        }
        if (fallback == null) return Map.of();
        choices.put(m.id, fallback);
        return Map.of(Route.FORWARD, fallbackLeg);
    }

    private static Point point(Vec3 pos) { return new Point(pos.x, pos.y, pos.z); }

    static boolean outsideThreats(Vec3 from, Vec3 to, List<Point> threats) {
        return RecoveryDetourPolicy.outsideThreats(point(from), point(to), threats);
    }

    static double segmentExposure(CoverTactics.Field field, Vec3 pos, Vec3 next, List<Point> threats) {
        return RecoveryDetourPolicy.segmentExposure(field, point(pos), point(next), threats);
    }

    private enum DetourMiss { REGION, GRAPH, RECHECK }
    private record DetourResult(Leg leg, DetourMiss miss) {}

    // Filter vanilla's real walking graph. No invented nodes, chunk loading or manual canReach flag.
    private static DetourResult detour(ServerLevel world, Encounter e, Pillager p, CoverField field, Candidate candidate,
                              Point seen, long now, Purpose purpose, Origin origin) {
        var start = p.blockPosition();
        var low = start.offset(-12, -12, -12);
        var high = start.offset(12, 12, 12);
        if (!world.hasChunksAt(low, high)) return new DetourResult(null, DetourMiss.REGION);
        var hide = candidate.hide();
        var end = new BlockPos(hide.x(), hide.y(), hide.z());
        double remaining = CoverCoordinator.range(hide, seen);
        double floor = purpose == Purpose.REPOSITION || purpose == Purpose.SEEK_COVER
                ? Math.min(remaining, distance(p.position(), seen) - .5) : remaining;
        var slots = SquadManager.get(world).occupancy;
        var evaluator = new WalkNodeEvaluator() {
            @Override public int getNeighbors(Node[] nodes, Node from) {
                int count = super.getNeighbors(nodes, from), keep = 0;
                var a = new Foot(from.x, from.y, from.z);
                for (int i = 0; i < count; i++) {
                    var b = nodes[i];
                    if (b.y != hide.y()) continue;
                    var step = new Foot(b.x, b.y, b.z);
                    if (CoverCoordinator.range(step, seen) + .01 < floor || !field.walkable(step)
                            || !HazardSensor.cool(world, b.asBlockPos()) || !slots.free(e.id, p.getUUID(), null, step, now)) continue;
                    double cost = RecoveryDetourPolicy.segmentExposure(field, a.at(0), step.at(0), e.cover.threats);
                    if (RecoveryDetourPolicy.edge(origin, start.equals(from.asBlockPos()), cost)) nodes[keep++] = b;
                }
                return keep;
            }
        };
        var path = new PathFinder(evaluator, RecoveryDetourPolicy.VISITS).findPath(
                new PathNavigationRegion(world, low, high), p, Set.of(end), 10, 0, 1);
        if (path == null || path.isDone() || !path.canReach() || path.getNodeCount() == 0
                || !start.equals(path.getNodePos(0)) || !end.equals(path.getNodePos(path.getNodeCount() - 1)))
            return new DetourResult(null, DetourMiss.GRAPH);
        var checked = leg(world, e, p, field, candidate, seen, now, purpose, path);
        return new DetourResult(checked, checked == null ? DetourMiss.RECHECK : null);
    }

    private static Foot pathFoot(Path path, int index) {
        var b = path.getNodePos(index);
        return new Foot(b.getX(), b.getY(), b.getZ());
    }

    // Never skip a move to a different cell. Validate the real off-centre departure and both
    // diagonal flanks before navigating. A later node may not spend the departure budget again.
    private static double departureCost(ServerLevel level, Encounter e, Pillager p, CoverField field, Path path, long now) {
        int index = path.getNextNodeIndex();
        if (index < 1 || path.isDone()) return Double.POSITIVE_INFINITY;
        var pos = p.position();
        var next = pathFoot(path, index);
        var center = CoverField.center(next);
        if (index == 1) {
            var start = pathFoot(path, 0);
            var slots = SquadManager.get(level).occupancy;
            if (!RecoveryDeparturePolicy.inside(start, next, point(pos))
                    || !RecoveryDeparturePolicy.corridor(start, next, f -> field.walkable(f)
                        && HazardSensor.cool(level, new BlockPos(f.x(), f.y(), f.z()))
                        && slots.free(e.id, p.getUUID(), null, f, now))
                    || !level.noCollision(p, p.getBoundingBox().expandTowards(center.subtract(pos))))
                return Double.POSITIVE_INFINITY;
        }
        double first = index == 1 ? segmentExposure(field, pos, center, e.cover.threats) : 0;
        double tail = index == 1 ? exposureCost(field, center, path, e.cover.threats, 2)
                : exposureCost(field, pos, path, e.cover.threats);
        return RecoveryDeparturePolicy.exposure(first, tail) ? first : Double.POSITIVE_INFINITY;
    }

    private static double exposureCost(CoverField field, Vec3 pos, Path path, List<Point> threats) {
        return exposureCost(field, pos, path, threats, path.getNextNodeIndex());
    }

    private static double exposureCost(CoverField field, Vec3 pos, Path path, List<Point> threats, int first) {
        return measureExposure(field, pos, path, threats, first).total();
    }

    private record PathExposure(double toStart, double total) {}

    // Keep the original summation order and early stop. The graph omits the approach to node zero.
    private static PathExposure measureExposure(CoverField field, Vec3 pos, Path path, List<Point> threats, int first) {
        double exposed = 0, toStart = Double.NaN;
        for (int i = first; i < path.getNodeCount(); i++) {
            var b = path.getNodePos(i);
            var next = new Vec3(b.getX() + .5, b.getY(), b.getZ() + .5);
            exposed += segmentExposure(field, pos, next, threats);
            if (i == 0) toStart = exposed;
            if (!Double.isFinite(exposed)) return new PathExposure(toStart, Double.POSITIVE_INFINITY);
            pos = next;
        }
        return new PathExposure(toStart, exposed);
    }

    private static boolean busyRecovery(Encounter.Member m, long now) {
        return m.peek != null || m.reloadStarted >= 0 || now < m.coverAfter || now < m.relocateUntil
                || now < m.hurtUntil || pinned(m, now);
    }

    private static Origin recoveryOrigin(CoverField field, Pillager p, List<Point> threats, boolean hard) {
        if (!field.walkable(foot(p)) || !outsideThreats(p.position(), p.position(), threats)) return null;
        if (hard) return Origin.SAFE;
        var pos = p.position();
        return RecoveryManeuverPolicy.screened(field, new Point(pos.x, pos.y, pos.z), threats)
                ? Origin.SCREENED : Origin.EXPOSED;
    }

    // A different cell on the same line isn't an alternate angle. Prefer a genuine sideways
    // displacement or correction towards ideal; a verified peek or upgraded screen also suffices.
    static boolean alternatePosition(Vec3 from, Vec3 to, Point seen, double ideal, boolean window, Origin origin) {
        if (window || origin == Origin.SCREENED) return true;
        double here = distance(from, seen);
        double cross = (to.x - from.x) * (seen.z() - from.z) - (to.z - from.z) * (seen.x() - from.x);
        return Math.abs(cross) >= .75 * here || Math.abs(distance(to, seen) - ideal) + .5 < Math.abs(here - ideal);
    }

    static int recoveryRank(Purpose purpose) {
        return switch (purpose) {
            case FORWARD, RELAY -> 0;
            case REPOSITION -> 1;
            case SEEK_COVER -> 2;
        };
    }

    private RecoveryRoute scoreRoute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, CoverField field,
                                     Point seen, long now, Member sample, Origin origin, Candidate c, Purpose purpose,
                                     Leg leg, Destination dest, double cost, Path alternate, Double defaultCost, Failure fallback,
                                     boolean directDeparture) {
        var pos = p.position();
        double remaining = dest.remainingDistance();
        boolean window = purpose != Purpose.SEEK_COVER && reliefWindow(level, e, m, p, field, c.hide(), seen, now);
        if (purpose == Purpose.REPOSITION && !alternatePosition(pos, CoverField.center(c.hide()), seen,
                sample.gun().band().ideal(), window, origin)) return null;
        if (window) dest = new Destination(c.hide(), remaining, leg.eta(), true, true);
        boolean relay = recoveryMove.chain(e.target, m.id).issued() > 0 && !recoveryMove.retryPending(e.target, m.id);
        double score = purpose == Purpose.SEEK_COVER ? -leg.length()
                : (window ? 100 : 0) + (remaining <= FireControl.range(m.role, e.environment) ? 15 : 0)
                + (relay ? 8 : 0) + sample.contact().distance() - remaining - cost * 4 - leg.eta() * .03
                + positionBonus(sample.gun().band(), sample.contact().distance(), remaining);
        // No active fire: preserve every legal way out. Do not cancel a live route when the screen shifts.
        if (m.role == Role.CAPTAIN && purpose != Purpose.SEEK_COVER) {
            var screen = CaptainScreen.capture(level, e, m, p, new Vec3(seen.x(), seen.y(), seen.z()), true, now);
            if (screen != null) {
                int rank = screen.rank(CoverField.center(c.hide()), leg.path());
                score -= rank == 0 ? 125 : rank == 1 ? 5 : 0;
            }
        }
        return new RecoveryRoute(sample, origin, c, dest, cost, score, m.weapon, purpose, pos, alternate, defaultCost, fallback, directDeparture);
    }

    private static boolean better(RecoveryRoute route, RecoveryRoute best) {
        return best == null || recoveryRank(route.purpose()) < recoveryRank(best.purpose())
                || recoveryRank(route.purpose()) == recoveryRank(best.purpose()) && route.score() > best.score();
    }

    private RecoveryManeuverPolicy.Roster recoveryRoster;

    // This exception is only for one unarmed recovery leg. A lost link, active retreat or
    // unknown body must still veto movement. Never add the casualty to the planner's team.
    private boolean accounted(ServerLevel level, Encounter e, RecoveryManeuverPolicy.Roster roster, long now) {
        return roster != null && roster.complete(e.maneuverRoster(), id -> {
            var ally = e.members.get(id);
            if (ally == null || ally.role == Role.CAPTAIN || ally.missingSince >= 0 || !ally.wounded.rear()
                    || ally.peek != null || ally.reloadStarted >= 0 || pinned(ally, now) || now < ally.hurtUntil
                    || e.captain == null || e.squadCommand == null || !e.squadCommand.activeFor(e.captain, now)) return false;
            var captain = SquadManager.loaded(level, e, e.captain);
            var p = SquadManager.loaded(level, e, id);
            return captain != null && captain.isAlive() && !captain.isNoAi() && fit(captain)
                    && p != null && p.isAlive() && !p.isNoAi() && WoundedCombat.critical(p) && !fit(p)
                    && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))
                    && p.getNavigation().isDone() && p.getDeltaMovement().horizontalDistanceSqr() < .003
                    && HazardSensor.cool(level, p.blockPosition());
        });
    }

    private boolean tryRecovery(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map,
                                CoverField field, Point seen, List<Member> samples, Decision result,
                                boolean defensive, long now) {
        if (!recoveryMove.available(now) || result.status() != TeamPhasePlanner.Status.NO_ACTIVE_FIRE) return false;
        // Recovery may stand down only for firepower which the formal planner could actually
        // execute now. A static line on a wounded/empty/reloading gun caused a mutual veto:
        // planner said NO_ACTIVE_FIRE while recovery said LANE_EXISTS and nobody could move.
        boolean lane = samples.stream().anyMatch(RecoveryManeuverPolicy::hasUsableLane);
        boolean busy = samples.stream().anyMatch(s -> s.gun().reloading() || s.gun().rounds() == 0 && s.hardCover())
                || e.members.values().stream().anyMatch(m -> m.role != Role.SNIPER && (m.reloadStarted >= 0 || m.peek != null));
        var roster = new RecoveryManeuverPolicy.Roster(e.maneuverRoster(), team.keySet());
        var gate = new RecoveryManeuverPolicy.Gate(result.status(), e.captain, e.target, roster.linked(), plan != null,
                preparation.order() != null || understudy.order() != null, emergency, e.withdrawing(),
                defensive || now < e.threatUntil || !evading.isEmpty() || !accounted(level, e, roster, now)
                        || exposure != null || busy || e.cover.threats.isEmpty(), lane);
        RecoveryRoute best = null;
        int protectedStarts = 0, exposedStarts = 0, unsafeStarts = 0, checks = 0, reachable = 0;
        int candidates = 0, same = 0, avoided = 0, range = 0, etaLimit = 0, occupied = 0, badLeg = 0;
        int unknownOrNear = 0, overexposed = 0, noGain = 0;
        int capped = 0, interrupted = 0, lostStart = 0, pathEta = 0, longExposed = 0;
        int retryStarts = 0, noProgress = 0, extendedChecks = 0, extendedSkipped = 0;
        int seekExposed = 0, screenedExposed = 0, safeExposed = 0;
        int detourChecks = 0, detourMiss = 0, detourRejected = 0;
        int detourRegion = 0, detourGraph = 0, detourRecheck = 0;
        int heightReject = 0, extendedTailChecks = 0, lowSuppressStarts = 0;
        int lowUnsafe = 0, lowIneligible = 0, allyReject = 0, badIncomplete = 0, badInterior = 0;
        var audit = new RecoveryProbeAudit();
        int retryInterior = 0, retryEta = 0;
        record Start(Member sample, Origin origin, int issued) {}
        record Probe(Candidate cover, Purpose purpose, double remaining, int ceiling, int extendedOrdinal) {}
        record Retry(Start start, Probe probe, Failure failure, Double defaultExposure) {}
        record Departure(Start start, Probe probe, Path path) {}
        var spares = new ArrayList<Retry>();
        Retry deferred = null;
        var departures = new ArrayList<Departure>();
        var starts = new ArrayList<Start>();
        probeBudget.begin(gate.focus());
        extendedWindow.retain(e.members.keySet());
        if (gate.open()) for (var sample : samples) {
            var id = UUID.fromString(sample.id());
            var p = team.get(id);
            var m = e.members.get(id);
            boolean low = sample.gun().live() && sample.gun().rounds() < 6 && sample.contact().suppressionLane()
                    && !sample.contact().aimedLane();
            var origin = still(m, p) && HazardSensor.cool(level, p.blockPosition())
                    ? recoveryOrigin(field, p, e.cover.threats, sample.hardCover()) : null;
            if (origin == null) { unsafeStarts++; if (low) lowUnsafe++; continue; }
            if (origin == Origin.EXPOSED) exposedStarts++; else protectedStarts++;
            var chain = recoveryMove.chain(gate.focus(), id);
            if (chain.issued() >= RecoveryManeuverPolicy.MAX_STEPS) capped++;
            else if (chain.issued() > 0 && chain.landed() == null && !recoveryMove.retryPending(gate.focus(), id)) interrupted++;
            else if (!recoveryMove.permitsStart(gate.focus(), id, origin, foot(p))) lostStart++;
            else if (recoveryMove.eligibleStep(gate, sample, origin, foot(p), busyRecovery(m, now), now)) {
                if (recoveryMove.retryPending(gate.focus(), id)) retryStarts++;
                if (sample.contact().suppressionLane() && sample.gun().rounds() < 6) lowSuppressStarts++;
                starts.add(new Start(sample, origin, chain.issued()));
                continue;
            }
            if (low) lowIneligible++;
        }
        starts.sort(Comparator.comparing(s -> s.origin() == Origin.EXPOSED));
        var scanAudit = RecoveryScanAudit.sample(e.arena,
                e.arena && TacticalConfig.SPEC.isLoaded() && TacticalTrace.enabled(),
                starts.size(), now, lastRecoveryScanTrace);
        var squadFeet = new HashSet<Foot>();
        if (!starts.isEmpty()) for (var id : roster.line()) {
            var ally = team.get(id);
            if (ally == null) ally = SquadManager.loaded(level, e, id);
            if (ally == null) return false;
            squadFeet.add(foot(ally));
        }
        for (var start : starts) {
            var sample = start.sample();
            var origin = start.origin();
            if (origin == Origin.EXPOSED && best != null && best.origin() != Origin.EXPOSED) break;
            var id = UUID.fromString(sample.id());
            var p = team.get(id);
            var m = e.members.get(id);
            var pos = p.position();
            var costs = CoverField.dryCosts(map, foot(p), true);
            int fireRange = FireControl.range(m.role, e.environment);
            var pool = new RecoverySearchWindow.Pool(squadFeet);
            double here = sample.contact().distance();
            var probes = new ArrayList<Probe>();
            // Don't let endpoints we already know will fail consume the entire 96/32 scan.
            // Priority only: the actual cover, route, occupancy and exposure checks still apply.
            var from = foot(p);
            var hides = field.candidates(e.cover.threats, costs, e.cover.segments(map), Set.of(), hide -> {
                if (hide.equals(from) || hide.y() != p.getBlockY()) return false;
                double remaining = CoverCoordinator.range(hide, seen);
                var purpose = RecoveryManeuverPolicy.routePurpose(origin, sample.gun().band(), here, remaining, start.issued());
                return purpose != null && RecoveryManeuverPolicy.useful(purpose, here, remaining, fireRange)
                        && eta(pos.distanceTo(CoverField.center(hide)))
                        <= RecoveryManeuverPolicy.routeMaxEta(origin, purpose, here - remaining);
            }, scanAudit);
            for (var c : hides) {
                candidates++;
                if (c.hide().equals(foot(p))) { same++; continue; }
                if (now < m.avoidUntil && c.id().equals(m.avoidCover)) { avoided++; continue; }
                double remaining = CoverCoordinator.range(c.hide(), seen);
                var purpose = RecoveryManeuverPolicy.routePurpose(origin, sample.gun().band(), here, remaining, start.issued());
                if (purpose == null) { range++; continue; }
                if (!RecoveryManeuverPolicy.useful(purpose, here, remaining, fireRange)) { noProgress++; continue; }
                int ceiling = RecoveryManeuverPolicy.routeMaxEta(origin, purpose, here - remaining);
                int lowerBound = eta(pos.distanceTo(CoverField.center(c.hide())));
                if (lowerBound > ceiling) { etaLimit++; continue; }
                if (!SquadManager.get(level).occupancy.free(e.id, id, c.id(), c.hide(), now)) { occupied++; continue; }
                // leg() requires a flat route. Don't spend a limited search on an impossible endpoint.
                if (c.hide().y() != p.getBlockY()) { heightReject++; continue; }
                int ordinal = pool.ordinal(c.hide(), lowerBound);
                if (ordinal == RecoverySearchWindow.Pool.ALLY) { allyReject++; continue; }
                probes.add(new Probe(c, purpose, remaining, ceiling, ordinal));
            }
            if (scanAudit != null) scanAudit.endpoints(probes.size());
            var windowSlots = extendedWindow.take(id, gate.focus(), foot(p), pool.size());
            for (var probe : probes) {
                var c = probe.cover();
                var purpose = probe.purpose();
                double remaining = probe.remaining();
                int ceiling = probe.ceiling();
                if (probe.extendedOrdinal() >= 0) {
                    if (!windowSlots.includes(probe.extendedOrdinal())) { extendedSkipped++; continue; }
                    if (probe.extendedOrdinal() >= RecoveryManeuverPolicy.EXTRA_PATHS_PER_MOVER) extendedTailChecks++;
                    extendedChecks++;
                }
                checks++;
                var checked = checkedLeg(level, e, p, field, c, seen, now, purpose, null);
                var leg = checked.leg();
                if (leg == null || leg.eta() > ceiling) {
                    var failure = leg == null ? checked.failure() : Failure.ETA;
                    if (leg == null) badLeg++;
                    switch (failure) {
                        case FIXED -> audit.reject(checked.fixed());
                        case INCOMPLETE -> badIncomplete++;
                        case INTERIOR -> badInterior++;
                        case ETA -> { etaLimit++; pathEta++; audit.overrun(m.slot, purpose, leg.eta(), ceiling); }
                    }
                    var feet = foot(p);
                    if (RecoveryDetourPolicy.worthRetrying(failure, feet, c.hide(), pos.distanceTo(CoverField.center(feet)), ceiling))
                        spares.add(new Retry(start, probe, failure, null));
                    else if (failure == Failure.ETA && leg.path().getNodeCount() >= 2
                            && RecoveryDeparturePolicy.candidate(origin, purpose, leg.path().getNextNodeIndex(), point(pos),
                                    pathFoot(leg.path(), 0), pathFoot(leg.path(), 1), leg.length()))
                        departures.add(new Departure(start, probe, leg.path()));
                    continue;
                }
                reachable++;
                double cost = exposureCost(field, pos, leg.path(), e.cover.threats);
                if (!Double.isFinite(cost)) { unknownOrNear++; continue; }
                double defaultCost = cost;
                Path alternate = null;
                var dest = new Destination(c.hide(), remaining, leg.eta(), true);
                if (!RecoveryManeuverPolicy.routeCost(origin, purpose, dest, cost, here)) {
                    overexposed++;
                    switch (origin) {
                        case EXPOSED -> seekExposed++;
                        case SCREENED -> screenedExposed++;
                        case SAFE -> safeExposed++;
                    }
                    if (leg.eta() > RecoveryManeuverPolicy.MAX_ETA) longExposed++;
                    if (!probeBudget.primary(overexposed - 1)) {
                        if (probeBudget.deferredPrimary(overexposed - 1))
                            deferred = new Retry(start, probe, null, defaultCost);
                        continue;
                    }
                    detourChecks++;
                    var resultPath = detour(level, e, p, field, c, seen, now, purpose, origin);
                    leg = resultPath.leg();
                    if (leg == null) {
                        detourMiss++;
                        switch (resultPath.miss()) {
                            case REGION -> detourRegion++;
                            case GRAPH -> detourGraph++;
                            case RECHECK -> detourRecheck++;
                        }
                        continue;
                    }
                    alternate = leg.path();
                    var measured = measureExposure(field, pos, alternate, e.cover.threats, alternate.getNextNodeIndex());
                    cost = measured.total();
                    dest = new Destination(c.hide(), remaining, leg.eta(), true);
                    if (!RecoveryDetourPolicy.accepts(origin, purpose, dest, cost, here)) {
                        detourRejected++;
                        if (TacticalTrace.enabled()) audit.rejectedDetour(m.slot, null, origin, purpose, dest,
                                ceiling, measured.toStart(), cost);
                        continue;
                    }
                }
                var route = scoreRoute(level, e, m, p, field, seen, now, sample, origin, c, purpose,
                        leg, dest, cost, alternate, defaultCost, null, false);
                if (route == null) noGain++;
                else if (better(route, best)) best = route;
            }
        }
        // The third primary may precede the first departure in the stream. Only now can we
        // return its slot if the owed pool vanished. Charge it once; no spare fits in that case.
        boolean reclaim = probeBudget.resolvePools(spares.size(), departures.size()) && deferred != null;
        var spare = probeBudget.spares(overexposed, detourChecks + (reclaim ? 1 : 0),
                spares.size(), departures.size(), best != null);
        var retries = reclaim ? List.of(deferred) : spares;
        for (int i = 0; i < retries.size(); i++) {
            if (!reclaim && !spare.includes(i)) continue;
            var item = retries.get(i);
            var sample = item.start().sample();
            var origin = item.start().origin();
            var probe = item.probe();
            var id = UUID.fromString(sample.id());
            var p = team.get(id);
            if (item.failure() == Failure.INTERIOR) retryInterior++;
            else if (item.failure() == Failure.ETA) retryEta++;
            detourChecks++;
            var resultPath = detour(level, e, p, field, probe.cover(), seen, now, probe.purpose(), origin);
            var leg = resultPath.leg();
            if (leg == null) {
                detourMiss++;
                switch (resultPath.miss()) {
                    case REGION -> detourRegion++;
                    case GRAPH -> detourGraph++;
                    case RECHECK -> detourRecheck++;
                }
                continue;
            }
            var measured = measureExposure(field, p.position(), leg.path(), e.cover.threats, leg.path().getNextNodeIndex());
            double cost = measured.total();
            var dest = new Destination(probe.cover().hide(), probe.remaining(), leg.eta(), true);
            if (!RecoveryDetourPolicy.accepts(origin, probe.purpose(), dest, cost, sample.contact().distance())) {
                detourRejected++;
                if (TacticalTrace.enabled()) audit.rejectedDetour(e.members.get(id).slot, item.failure(), origin,
                        probe.purpose(), dest, probe.ceiling(), measured.toStart(), cost);
                continue;
            }
            var route = scoreRoute(level, e, e.members.get(id), p, field, seen, now, sample, origin, probe.cover(),
                    probe.purpose(), leg, dest, cost, leg.path(), item.defaultExposure(), item.failure(), false);
            if (route == null) noGain++;
            else if (better(route, best)) best = route;
        }
        // Last resort only. Reuse the unused budget and an actual vanilla path, not another search.
        var departuresNow = probeBudget.departures(departures.size(), detourChecks, best != null);
        int departureChecks = 0, departureRecheck = 0, departureUnsafe = 0;
        for (int i = 0; i < departures.size(); i++) {
            if (!departuresNow.includes(i)) continue;
            departureChecks++;
            var item = departures.get(i);
            var sample = item.start().sample();
            var origin = item.start().origin();
            var probe = item.probe();
            var id = UUID.fromString(sample.id());
            var p = team.get(id);
            var path = item.path().copy();
            path.advance(); // independent cursor: leave navigation and the original path untouched
            var leg = leg(level, e, p, field, probe.cover(), seen, now, probe.purpose(), path);
            if (leg == null || leg.eta() > probe.ceiling()) { departureRecheck++; continue; }
            double cost = departureCost(level, e, p, field, path, now);
            var dest = new Destination(probe.cover().hide(), probe.remaining(), leg.eta(), true);
            if (!RecoveryDetourPolicy.accepts(origin, probe.purpose(), dest, cost, sample.contact().distance())) {
                departureUnsafe++; continue;
            }
            var route = scoreRoute(level, e, e.members.get(id), p, field, seen, now, sample, origin, probe.cover(),
                    probe.purpose(), leg, dest, cost, path, null, Failure.ETA, true);
            if (route != null && better(route, best)) best = route;
        }
        probeBudget.finish(best != null, !spares.isEmpty() && spare.count() == 0,
                !departures.isEmpty() && departureChecks == 0);
        if (scanAudit != null) {
            lastRecoveryScanTrace = now;
            TacticalTrace.log(level, e, null, "TEAM_RECOVERY_SCAN", scanAudit.fields(samples.size(), starts.size(), checks));
        }
        if (best != null) {
            var m = e.members.get(UUID.fromString(best.member().id()));
            var c = best.cover();
            if (CoverCoordinator.reserve(level, e, m, c.id(), c.hide(), now)) {
                boolean retry = recoveryMove.retryPending(gate.focus(), m.id);
                int fireRange = FireControl.range(m.role, e.environment);
                if (recoveryMove.grantRoute(gate, best.member(), best.origin(), foot(team.get(m.id)), busyRecovery(m, now),
                        best.dest(), best.exposure(), fireRange, now)) {
                    recoveryRoute = best;
                    recoveryRoster = roster;
                    recoveryProgress = null;
                    exposedTicks = 0;
                    noFireFocus = null;
                    lower(m, team.get(m.id));
                    TacticalTrace.log(level, e, m, "TEAM_RECOVERY_MOVE_GRANT", "focus", e.target, "start", now,
                            "settledCasualties", roster.line().size() - roster.linked().size(),
                            "until", recoveryMove.active().until(), "origin", best.origin(), "feet", c.hide(),
                            "remaining", best.dest().remainingDistance(), "exposed", best.exposure(), "window", best.dest().reliefWindow(),
                            "purpose", best.purpose(), "eta", best.dest().etaTicks(), "candidates", candidates,
                            "checks", checks, "reachable", reachable, "exposureTickLimit", best.limit(recoveryMove.active()),
                            "detour", best.detour() != null, "defaultExposed", best.defaultExposure(), "detourChecks", detourChecks,
                            "step", recoveryMove.chain(e.target, m.id).issued(), "fromRange", best.member().contact().distance(),
                            "ideal", best.member().gun().band().ideal(), "fireRange", fireRange, "retry", retry,
                            "extendedChecks", extendedChecks, "noProgress", noProgress, "extendedSkipped", extendedSkipped,
                            "heightReject", heightReject, "extendedTailChecks", extendedTailChecks, "lowSuppressStarts", lowSuppressStarts,
                            "lowSuppressUnsafe", lowUnsafe, "lowSuppressIneligible", lowIneligible, "badLeg", badLeg,
                            "badFixed", audit.fixedTotal(), "badIncomplete", badIncomplete, "badInterior", badInterior, "pathEtaReject", pathEta,
                            "allyReject", allyReject, "fixedReasons", audit.fixedReasons(), "closestPathEta", audit.closestOverrun(),
                            "straightEtaReject", etaLimit - pathEta, "spareBoundReject", badInterior + pathEta - spares.size(),
                            "sparePool", spares.size(), "retryInterior", retryInterior, "retryEta", retryEta, "fallback", best.fallback(),
                            "directDeparture", best.directDeparture(), "departurePool", departures.size(), "departureChecks", departureChecks,
                            "departureRecheck", departureRecheck, "departureUnsafe", departureUnsafe,
                            "detourMiss", detourMiss, "detourRejected", detourRejected, "detourRegion", detourRegion,
                            "detourGraph", detourGraph, "detourRecheck", detourRecheck, "detourDetails", audit.detourDetails());
                    return true;
                }
                CoverCoordinator.release(level, e, m, false, "recovery_refused");
            }
        }
        recoveryMove.defer(now);
        TacticalTrace.log(level, e, e.members.get(e.captain), "TEAM_RECOVERY_MOVE_DENY", "focus", e.target,
                "reason", lane ? "LANE_EXISTS" : busy ? "GUN_OR_PEEK_BUSY" : !gate.open() ? "COMMAND_OR_DANGER"
                        : starts.isEmpty() ? "NO_ELIGIBLE_MOVER" : candidates == 0 ? "NO_COVER_CANDIDATE"
                        : checks == 0 ? "FILTERED_CANDIDATES" : best != null ? "RESERVATION_OR_STATE"
                        : noGain > 0 ? "NO_ALTERNATE_POSITION" : reachable == 0 ? "NO_SAFE_LEG"
                        : overexposed > 0 ? "EXPOSURE_LIMIT" : "UNKNOWN_OR_NEAR",
                "protectedStarts", protectedStarts, "exposedStarts", exposedStarts, "unsafeStarts", unsafeStarts,
                "origins", starts.size(), "candidates", candidates, "same", same, "avoided", avoided, "rangeReject", range,
                "etaReject", etaLimit, "occupied", occupied, "checks", checks, "badLeg", badLeg, "reachable", reachable,
                "unknownOrNear", unknownOrNear, "overexposed", overexposed, "noGain", noGain,
                "stepCap", capped, "noArrival", interrupted, "lostStart", lostStart, "pathEtaReject", pathEta, "longExposed", longExposed,
                "retryStarts", retryStarts, "noProgress", noProgress, "extendedChecks", extendedChecks, "extendedSkipped", extendedSkipped,
                "seekExposed", seekExposed, "screenedExposed", screenedExposed, "safeExposed", safeExposed,
                "detourChecks", detourChecks, "detourMiss", detourMiss, "detourRejected", detourRejected,
                "detourRegion", detourRegion, "detourGraph", detourGraph, "detourRecheck", detourRecheck,
                "detourDetails", audit.detourDetails(),
                "badFixed", audit.fixedTotal(), "badIncomplete", badIncomplete, "badInterior", badInterior,
                "allyReject", allyReject, "fixedReasons", audit.fixedReasons(), "closestPathEta", audit.closestOverrun(),
                "straightEtaReject", etaLimit - pathEta, "spareBoundReject", badInterior + pathEta - spares.size(),
                "sparePool", spares.size(), "retryInterior", retryInterior, "retryEta", retryEta,
                "departurePool", departures.size(), "departureChecks", departureChecks,
                "departureRecheck", departureRecheck, "departureUnsafe", departureUnsafe,
                "lowSuppressUnsafe", lowUnsafe, "lowSuppressIneligible", lowIneligible,
                "heightReject", heightReject, "extendedTailChecks", extendedTailChecks, "lowSuppressStarts", lowSuppressStarts);
        return false;
    }

    static boolean ownsRecovery(CoverOccupancy slots, UUID squad, UUID mover, Foot feet, long now) {
        return slots.owns(squad, mover, feet, false, now);
    }

    private void endRecovery(ServerLevel level, Encounter e, long now, String reason) {
        endRecovery(level, e, now, reason, null);
    }

    private void endRecovery(ServerLevel level, Encounter e, long now, String reason, Foot protectedArrival) {
        var lease = recoveryMove.active();
        if (lease == null) return;
        var m = e.members.get(lease.mover());
        var p = SquadManager.loaded(level, e, lease.mover());
        if (m != null && ownsRecovery(SquadManager.get(level).occupancy, e.id, m.id, lease.destination().feet(), now))
            CoverCoordinator.release(level, e, m, false, reason);
        if (m != null && p != null && !emergency && !evading.contains(m.id)) {
            GunnerBrain.stop(m, p);
            lower(m, p);
        }
        var purpose = recoveryRoute.purpose();
        boolean detour = recoveryRoute.detour() != null;
        boolean retry = false;
        if (protectedArrival == null) retry = recoveryMove.interrupt(now, reason, exposedTicks);
        else recoveryMove.finish(now, protectedArrival, true);
        recoveryRoute = null;
        recoveryRoster = null;
        recoveryEnded = now;
        retryAt = now + 1;
        noFireFocus = null;
        e.cover.replan();
        TacticalTrace.log(level, e, m, "TEAM_RECOVERY_MOVE_END", "start", lease.start(), "focus", lease.focus(),
                "reason", reason, "origin", lease.origin(), "exposedTicks", exposedTicks, "purpose", purpose,
                "step", recoveryMove.chain(lease.focus(), lease.mover()).issued(), "until", lease.until(), "retryPending", retry,
                "detour", detour);
    }

    private void updateRecovery(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map,
                                Point seen, boolean defensive, long now) {
        var lease = recoveryMove.active();
        if (!lease.current(e.captain, e.target, team.keySet(), now) || now < e.threatUntil
                || !evading.isEmpty() || !accounted(level, e, recoveryRoster, now)) {
            endRecovery(level, e, now, "deadline_command_or_danger"); return;
        }
        var m = e.members.get(lease.mover());
        var p = team.get(m.id);
        var c = recoveryRoute.cover();
        var field = new CoverField(level, map);
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        int step = recoveryMove.chain(lease.focus(), m.id).issued();
        double here = distance(recoveryRoute.start(), seen), remaining = CoverCoordinator.range(c.hide(), seen);
        var currentPurpose = RecoveryManeuverPolicy.routePurpose(lease.origin(), recoveryRoute.member().gun().band(),
                here, remaining, step - 1);
        String invalid = busyRecovery(m, now) ? "busy_or_pinned"
                : !operable(m, g) || g.loadedRounds() <= 0 ? "gun_unavailable"
                : !g.gunId().toString().equals(recoveryRoute.weapon()) ? "weapon_changed"
                : !(SquadTactics.health(p) > MovementThreatPolicy.LOW_HEALTH) ? "low_health"
                : !HazardSensor.cool(level, p.blockPosition()) ? "local_hazard"
                : !safe(field, c.hide(), e.cover.threats) ? "destination_unsafe"
                : !HazardSensor.cool(level, new BlockPos(c.hide().x(), c.hide().y(), c.hide().z())) ? "destination_hazard"
                : !outsideThreats(p.position(), p.position(), e.cover.threats) ? "near_threat"
                : !RecoveryManeuverPolicy.useful(currentPurpose, here, remaining, FireControl.range(m.role, e.environment))
                    || recoveryRank(currentPurpose) != recoveryRank(recoveryRoute.purpose())
                    || lease.destination().etaTicks() > RecoveryManeuverPolicy.routeMaxEta(lease.origin(), currentPurpose, here - remaining)
                    ? "target_geometry" : null;
        if (invalid != null) { endRecovery(level, e, now, invalid); return; }
        if (recoveryRoute.limit(lease) == 0
                && !PeekController.protectedAt(field, p.position(), CoverTactics.Stance.STANDING, e.cover.threats)) {
            exposedTicks++;
            endRecovery(level, e, now, "exposure_limit"); return;
        }
        if (defensive || plan != null || preparation.order() != null || understudy.order() != null) {
            endRecovery(level, e, now, "command_preempted"); return;
        }
        if (!ownsRecovery(SquadManager.get(level).occupancy, e.id, m.id, c.hide(), now)) {
            endRecovery(level, e, now, "reservation_lost"); return;
        }
        boolean arrived = PeekController.arrived(p.position(), c.hide());
        var result = lease.check(now, true, arrived, arrived && recoveryProgress != null && foot(p).equals(c.hide())
                && protectedHere(field, p, e.cover.threats));
        if (result == RecoveryManeuverPolicy.Outcome.RESAMPLE) {
            reliefArrival = m.id;
            reliefFocus = lease.focus();
            reliefUntil = now + 8;
            TacticalTrace.log(level, e, m, "TEAM_RECOVERY_MOVE_ARRIVED", "start", lease.start(), "focus", lease.focus(),
                    "detour", recoveryRoute.detour() != null,
                    "feet", c.hide(), "origin", lease.origin(), "purpose", recoveryRoute.purpose(), "exposedTicks", exposedTicks,
                    "step", step, "actualRange", distance(p.position(), seen));
            endRecovery(level, e, now, "resample", foot(p)); return;
        }
        if (result == RecoveryManeuverPolicy.Outcome.STOP || now - (recoveryProgress == null ? lease.start() : recoveryProgress.tick()) > 10) {
            endRecovery(level, e, now, arrived ? "arrival_unprotected" : "stalled"); return;
        }
        if ((now - lease.start()) % 3 == 0) for (var entry : team.entrySet()) {
            if (entry.getKey().equals(m.id)) continue;
            var ally = e.members.get(entry.getKey());
            var actor = entry.getValue();
            var gun = sample(level, e, ally, actor, now, TaczGunAdapter.snapshot(actor).orElse(null));
            if (gun.live() && (direct(level, e, ally, actor) || gun.rounds() >= 6 && pressure(level, e, ally, actor, now) != null)) {
                endRecovery(level, e, now, "stationary_lane_restored"); return;
            }
        }
        // Refresh only the physical slot, never the maneuver deadline or a replacement CQB exit.
        if ((now - lease.start()) % (CoverOccupancy.TTL / 2) == 0 && !CoverCoordinator.reserve(level, e, m, c.id(), c.hide(), now))
            endRecovery(level, e, now, "reservation_lost");
    }

    private void runRecovery(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var lease = recoveryMove.active();
        var c = recoveryRoute.cover();
        var seen = e.cover.observed(e.target, now, FRESH);
        var manager = SquadManager.get(level);
        var map = manager.arena.terrain();
        lower(m, p);
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        if (seen == null || map == null || !accounted(level, e, recoveryRoster, now)
                || !lease.current(e.captain, e.target, recoveryRoster.linked(), now)
                || SquadManager.loaded(level, e, lease.issuer()) == null || busyRecovery(m, now) || e.withdrawing()
                || !operable(m, gun) || gun.loadedRounds() <= 0 || !gun.gunId().toString().equals(recoveryRoute.weapon())
                || now < e.threatUntil || !ownsRecovery(manager.occupancy, e.id, m.id, c.hide(), now)) {
            endRecovery(level, e, now, "interrupted"); return;
        }
        var field = new CoverField(level, map);
        if (recoveryProgress == null && recoveryOrigin(field, p, e.cover.threats,
                protectedHere(field, p, e.cover.threats)) != lease.origin()) {
            endRecovery(level, e, now, "origin_lost"); return;
        }
        // Count the departure tick too. Repathing and momentary protection never reset this budget.
        if (!PeekController.protectedAt(field, p.position(), CoverTactics.Stance.STANDING, e.cover.threats)
                && ++exposedTicks > recoveryRoute.limit(lease)) {
            endRecovery(level, e, now, "exposure_limit"); return;
        }
        var center = CoverField.center(c.hide());
        double d = p.position().distanceTo(center);
        if (foot(p).equals(c.hide())) {
            if (!safe(field, c.hide(), e.cover.threats) || !recoveryCost(segmentExposure(field, p.position(), center, e.cover.threats))) {
                endRecovery(level, e, now, "hide_lost"); return;
            }
            p.getMoveControl().setWantedPosition(center.x, center.y, center.z, Math.min(1, d * 1.5));
        } else {
            var alternate = recoveryRoute.detour();
            if (alternate != null && recoveryProgress != null && p.getNavigation().getPath() != alternate) {
                endRecovery(level, e, now, "detour_replaced"); return;
            }
            var path = leg(level, e, p, field, c, seen, now, recoveryRoute.purpose(), alternate);
            int ceiling = RecoveryManeuverPolicy.repathCeiling(lease);
            if (path == null || path.eta() > ceiling) { endRecovery(level, e, now, "unsafe_path"); return; }
            double cost = recoveryRoute.directDeparture() ? departureCost(level, e, p, field, path.path(), now)
                    : exposureCost(field, p.position(), path.path(), e.cover.threats);
            if (!recoveryCost(cost)) {
                endRecovery(level, e, now, "path_exposure_or_unknown"); return;
            }
            if (p.getNavigation().getPath() != path.path()
                    && (!p.getNavigation().moveTo(path.path(), MovementState.RUN.speedMultiplier())
                    || alternate != null && p.getNavigation().getPath() != alternate)) {
                endRecovery(level, e, now, "navigation_refused"); return;
            }
        }
        if (recoveryProgress == null || d < recoveryProgress.remaining() - .1) recoveryProgress = new Progress(d, now, null);
        GunnerBrain.movement(m, p, MovementState.RUN);
    }

    private boolean recoveryCost(double cost) {
        var r = recoveryRoute;
        double here = r.member().contact().distance();
        return r.detour() == null ? RecoveryManeuverPolicy.routeCost(r.origin(), r.purpose(), r.dest(), cost, here)
                : RecoveryDetourPolicy.accepts(r.origin(), r.purpose(), r.dest(), cost, here);
    }

    private void finishPreparation(ServerLevel level, Encounter e, long now, String reason, boolean planned) {
        var previous = preparation.order();
        preparation.finish(now, planned);
        if (previous == null) return;
        if (!planned) {
            prepareAborted = now;
            retryAt = now + TeamReadinessPolicy.BACKOFF;
            for (var id : previous.guns().keySet()) {
                var m = e.members.get(id);
                if (m != null) m.aimSince = -1;
            }
        }
        TacticalTrace.log(level, e, e.members.get(previous.issuer()), "TEAM_PREPARE_END", "start", previous.start(),
                "focus", previous.focus(), "reason", reason, "planned", planned);
    }

    private void finishUnderstudy(ServerLevel level, Encounter e, long now, String reason) {
        var order = understudy.order();
        if (order == null) return;
        var id = order.guns().keySet().iterator().next();
        boolean promoted = plan != null && order(id) != null && order(id).activeFire();
        understudy.finish(now, promoted);
        var m = e.members.get(id);
        if (!promoted && m != null) m.aimSince = -1;
        TacticalTrace.log(level, e, m, "TEAM_PREPARE_END", "mode", "UNDERSTUDY", "start", order.start(),
                "focus", order.focus(), "reason", reason, "planned", promoted);
    }

    private void end(ServerLevel level, Encounter e, String reason) {
        if (rejoin != null) endRejoin(level, e, rejoin, reason, level.getGameTime());
        coverShots.clear();
        cancelOpen(level, e, reason);
        endRecovery(level, e, level.getGameTime(), reason);
        finishUnderstudy(level, e, level.getGameTime(), reason);
        if (preparation.order() != null) finishPreparation(level, e, level.getGameTime(), reason, false);
        if (plan == null) return;
        if (exposure != null) exposure.withdraw(level, e, level.getGameTime(), reason);
        for (var id : reserved.keySet()) {
            var m = e.members.get(id);
            if (m == null) continue;
            CoverCoordinator.release(level, e, m, false, reason); // Never release a newly claimed CQB exit.
            var p = SquadManager.loaded(level, e, id);
            if (p != null && !evading.contains(id) && !emergency) GunnerBrain.stop(m, p);
        }
        TacticalTrace.log(level, e, null, "TEAM_PHASE_END", "plan", plan.issuedAt(), "reason", reason,
                "until", plan.issuedAt() + plan.leaseTicks());
        plan = null;
        review.reset();
        extra = null;
        aimedBursts.clear();
        reserved.clear();
        bands.clear();
        shots.clear();
        shotHands.clear();
        moving.clear();
        weapons.clear();
    }

    /** Keep the team-owned authority exactly coextensive with a live, loaded CAPTAIN member. */
    private void reconcileCommand(ServerLevel level, Encounter e, boolean captainPresent, long now) {
        var command = e.squadCommand;
        if (captainPresent) {
            if (command != null && command.active() && command.captainId().equals(e.captain)) return;
            if (command != null && command.active()) disbandCommand(level, e, now, "captain_changed");
            if (rejoin != null) endRejoin(level, e, rejoin, "command_replaced", now);
            watches.clear();
            awaitingRearm.clear();
            shotHands.clear();
            e.openSquadCommand(level, e.captain, now);
            var mode = OPEN_STARTUP.forEncounter(e.arena);
            open = mode == OpenReloadMode.OFF ? null : new OpenReloadPolicy();
            coverShots.clear();
            if (e.arena) TacticalTrace.log(level, e, null, "OPEN_RELOAD_MODE", "command", e.squadCommand.id(),
                    "mode", mode, "minWindow", OpenReloadPolicy.MIN_WINDOW, "maxTicks", OpenReloadPolicy.MAX_TICKS,
                    "gain", OpenReloadPolicy.GAIN, "maxTravel", OpenReloadPolicy.MAX_TRAVEL,
                    "startup", OPEN_STARTUP.name());
        } else if (command != null && command.active()) {
            disbandCommand(level, e, now, e.captain == null ? "captain_lost" : "captain_unavailable");
        }
    }

    /** Atomic captain-death/de-scope path: revoke all team-owned authority, then remove the command. */
    void disbandCommand(ServerLevel level, Encounter e, long now, String reason) {
        var command = e.squadCommand;
        if (exposure != null) handOff(level, e, reason);
        end(level, e, reason);
        open = null;
        watches.clear();
        awaitingRearm.clear();
        shotHands.clear();
        recovering = recoveryReload = false;
        noFireFocus = null;
        reliefArrival = null;
        reliefFocus = null;
        reliefUntil = -1;
        retryAt = now;
        if (command != null && command.active()) e.disbandSquadCommand(level, now, reason);
    }

    void yieldToAdvance(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (station.owns(m.id)) station.release(level, e, now, "forced_advance");
        longGuns.release(m, p, false);
        if (order(m.id) != null || preparation.order() != null || recoveryMove.active() != null
                || rejoin != null && rejoin.successor != null) end(level, e, "forced_advance");
        evading.add(m.id);
    }

    void interrupt(ServerLevel level, Encounter e, Encounter.Member m) {
        if (m.role == Role.SNIPER) return;
        evading.add(m.id);
        if (exposing(m.id)) handOff(level, e, "hazard");
        if (order(m.id) != null || preparation.order() != null || recoveryMove.active() != null
                || rejoin != null && rejoin.successor != null) end(level, e, "hazard");
    }

    // Never treat an unloaded or merely out-of-command teammate as a casualty. This is a
    // movement fallback only; the actual recovery gate still requires the entire roster.
    private static boolean disabledElement(ServerLevel level, Encounter e, long now) {
        var d = e.directiveFor(now, true);
        if (d == null || d.tempo() != Tempo.PRESSURE || !d.advance() || e.rival == null || e.playerMode()) return false;
        boolean found = false;
        for (var ally : e.members.values()) {
            if (ally.role == Role.SNIPER || !d.maneuverRoles().contains(ally.role)) continue;
            if (ally.missingSince >= 0 || ally.role != Role.ASSAULTER && ally.role != Role.SHOTGUNNER) return false;
            var p = SquadManager.loaded(level, e, ally.id);
            if (p == null || !p.isAlive() || p.isNoAi() || !ally.wounded.active() && fit(p)) return false;
            found = true;
        }
        return found;
    }

    // Set only by this tick's NO_COMMANDER/NO_TEAM exit, never by a normal rejected fire plan.
    private boolean commandGap;

    /** Return true only when the old allocator may offer a peek from the current station. */
    boolean update(ServerLevel level, Encounter e, TerrainMap map, long now, boolean cqb) {
        commandGap = false;
        boolean offerPeek = updatePlan(level, e, map, now, cqb);
        var directive = e.directiveFor(now, e.captain != null);
        boolean free = offerPeek && e.arena && localRecovery() && e.target != null && e.target.equals(noFireFocus)
                && e.squadCommand != null && e.squadCommand.activeFor(e.captain, now)
                && now >= e.holdUntil && now >= e.threatUntil && !e.waiting() && !e.paused();
        noPlan.update(now, e.captain, e.target, e.command, directive, free, refusedAt == now,
                free && evading.isEmpty() && disabledElement(level, e, now));
        longGuns.retain(e);
        // A HOLD may reposition a spare watch post only. The member tick checks the live
        // floor excluding that post, not the number of assignments or the last plan's shots.
        boolean hold = currentPlan(e) && plan.phase() == HOLD_FIRE && e.arena && !emergency
                && e.squadCommand != null && e.squadCommand.activeFor(e.captain, now)
                && now >= e.holdUntil && now >= e.threatUntil && preparation.order() == null && recoveryMove.active() == null;
        // A new distant sighting ends SEARCH, but is not necessarily a firing opportunity. A
        // rejected fire plan can use one unassigned gun for a checked bound, also between scans.
        boolean regroup = localRecovery() && e.arena && e.captain != null && e.target != null
                && now >= e.holdUntil && now >= e.threatUntil && !e.waiting() && !e.paused()
                && (e.command == null || e.command.type() != OrderType.WITHDRAW_TEAM
                && e.command.type() != OrderType.WITHDRAW_REAR) && (directive == null || directive.tempo() != Tempo.DEFENSIVE);
        boolean uncontested = managed && !cqb && !emergency
                        && extra == null && exposure == null && rejoin == null && understudy.order() == null
                        && (open == null || open.active() == null) && watches.isEmpty() && awaitingRearm.isEmpty()
                        && evading.isEmpty() && preparation.order() == null && recoveryMove.active() == null;
        boolean idle = uncontested && prepareAborted != now && recoveryEnded != now;
        station.update(level, e, now, (free || hold) && idle && !e.awaitingDirective(now, true),
                regroup && idle && refusedAt >= 0 && now - refusedAt <= 80,
                refusedAt >= 0 && now - refusedAt < NoPlanWindow.RETRY,
                now < e.threatUntil || e.members.values().stream().anyMatch(m -> m.role != Role.SNIPER && (pinned(m, now) || now < m.hurtUntil)),
                plan == null ? -1 : plan.issuedAt(), uncontested && now >= e.holdUntil && now >= e.threatUntil,
                commandGap && regroup && idle && e.maneuverRoster().size() <= 3
                        && e.members.values().stream().noneMatch(m -> longGuns.active(m.id)));
        // CQB can consume the member tick before execute(). Revoke our route before that handoff.
        if (cqb || e.captain != null && !noPlan.allows(now, e.captain, e.target, e.command)) {
            for (var m : e.members.values()) if (longGuns.active(m.id)) {
                var p = SquadManager.loaded(level, e, m.id);
                if (p == null) continue;
                // NO_TEAM deliberately clears noFireFocus. It must not revoke a solo RUN every tick.
                boolean solo = localRecovery() && transferScope(e, m, p) == LeaderlessAdvance.Scope.LONE_CAPTAIN;
                if (cqb || !solo && !earlyTransfer(e, m, p, now)) longGuns.release(m, p, evading.contains(m.id));
            }
        }
        return offerPeek;
    }

    private boolean updatePlan(ServerLevel level, Encounter e, TerrainMap map, long now, boolean cqb) {
        emergency = cqb;
        recovering = false;
        recoveryReload = false;
        evading.clear();
        var liveCaptain = e.captain == null ? null : SquadManager.loaded(level, e, e.captain);
        boolean captainPresent = liveCaptain != null && liveCaptain.isAlive() && e.members.containsKey(e.captain)
                && e.members.get(e.captain).role == Role.CAPTAIN;
        reconcileCommand(level, e, captainPresent, now);
        if (!openFeeds.isEmpty()) openFeeds.keySet().retainAll(e.members.keySet());
        if (open != null && (!watches.isEmpty() || !awaitingRearm.isEmpty())) observeOpenReloads(level, e, now);
        personal.entrySet().removeIf(s -> !e.members.containsKey(s.getKey()) || !s.getValue().fresh(e.target, now, FRESH));
        if (exposure != null && (cqb || map == null || e.withdrawing() || e.reactingToFirstContact(now)
                || SquadManager.loaded(level, e, exposure.id) == null))
            handOff(level, e, cqb ? "cqb" : "unavailable_or_withdraw");
        e.cover.refreshReports(e.target, e.lastSeen, e.seenAt, now);
        var seen = e.cover.observed(e.target, now, FRESH);
        boolean recent = e.cover.knows(e.target, now) || e.clue != null && now >= e.seenAt && now - e.seenAt <= 80;
        managed = cqb || e.target != null && !e.withdrawing() && !e.reactingToFirstContact(now) && recent;
        if (!managed || cqb) {
            traceDecision(level, e, now, cqb ? "CQB" : e.withdrawing() ? "WITHDRAWING" : e.target == null ? "NO_FOCUS"
                    : e.reactingToFirstContact(now) ? "REACTING" : "NO_REPORT", null, -1, Map.of());
            noFireFocus = null;
            end(level, e, cqb ? "cqb" : "search_react_or_withdraw");
            return false;
        }
        var captain = liveCaptain;
        boolean command = captainPresent;
        boolean withdrawal = command && e.command != null && e.command.canStart(now, true, true)
                && (e.command.type() == OrderType.WITHDRAW_TEAM || e.command.type() == OrderType.WITHDRAW_REAR);
        var directive = e.directiveFor(now, command);
        boolean defensive = now < e.holdUntil || directive != null && directive.tempo() == Tempo.DEFENSIVE;
        var team = new LinkedHashMap<UUID, Pillager>();
        boolean pinned = now < e.threatUntil;
        for (var m : e.members.values()) {
            if (m.role == Role.SNIPER) continue;
            if (e.breaker.owns(m.id)) {
                evading.add(m.id); // Ineligible for leases; still in the completeness roster.
                continue;
            }
            var p = SquadManager.loaded(level, e, m.id);
            // Invalidate the old membership before calculating the minimum fire floor or rotating.
            if (p == null || !fit(p)) continue;
            if (m.hazards.avoid(level, e, m, p, now)) {
                if (exposing(m.id)) handOff(level, e, "hazard");
                evading.add(m.id);
                continue;
            }
            if (!command || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))) continue;
            team.put(m.id, p);
            pinned |= pinned(m, now) || now < m.hurtUntil;
        }
        if (withdrawal || map == null || !team.containsKey(e.captain) || team.size() < WithdrawalPolicy.MIN_TEAM
                || seen == null) {
            traceDecision(level, e, now, withdrawal ? "WITHDRAWING" : map == null ? "NO_MAP"
                    : !team.containsKey(e.captain) ? "NO_COMMANDER" : team.size() < WithdrawalPolicy.MIN_TEAM ? "NO_TEAM"
                    : e.cover.knows(e.target, now) ? "STALE" : "NO_REPORT", null, team.size(), Map.of());
            if (withdrawal) handOff(level, e, "withdraw_order");
            end(level, e, withdrawal ? "withdraw_order" : "no_command_or_observation");
            recovering = prepareAborted != now && !withdrawal && map != null && e.cover.knows(e.target, now);
            recoveryReload = recovering && (!team.containsKey(e.captain) || team.size() < WithdrawalPolicy.MIN_TEAM);
            commandGap = recoveryReload;
            noFireFocus = null;
            return recovering;
        }
        // A teammate may prepare a gun between HOLDs, but the returner remains stopped and unarmed.
        boolean awaitingPlan = SUCCESSOR && e.arena && plan == null && rejoin != null && !rejoin.resumed
                && rejoin.successor != null && rejoin.successor.canInspect(now, e.captain, team.keySet(), pinned)
                && rejoin.focus.equals(e.target) && e.squadCommand != null && e.squadCommand.activeFor(e.captain, now)
                && rejoin.command.equals(e.squadCommand.id());
        if (plan == null && rejoin != null && rejoin.successor != null && !awaitingPlan)
            endRejoin(level, e, rejoin, rejoin.successor.waitExpired(now) ? "no_successor" : "successor_invalid", now);
        if (rejoin != null && ((plan == null ? !awaitingPlan : plan.phase() != HOLD_FIRE) || extra != null || exposure != null
                || recoveryMove.active() != null || recoveryEnded == now
                || preparation.order() != null && (!awaitingPlan || preparation.order().guns().containsKey(rejoin.member))
                || prepareAborted == now || understudy.order() != null || open == null || open.active() != null))
            endRejoin(level, e, rejoin, "phase_unavailable", now);
        if (recoveryMove.active() != null) {
            updateRecovery(level, e, team, map, seen, defensive, now);
            return false;
        }
        if (plan != null) {
            var validity = TeamPhaseValidity.check(plan, now, issuer, e.captain, focus, e.target, team.keySet());
            String reason = validity != TeamPhaseValidity.CURRENT ? validity.name()
                    : plan.phase() == LIMITED_ADVANCE && (pinned || defensive) ? "pinned_or_defensive"
                    : invalid(level, e, team, now);
            // Expiry can mask a simultaneous roster/command change. Recheck the last live
            // boundary against today's roster, then check actual current health, gun and path.
            if (rejoin != null && rejoin.successor == null && OpenReloadRejoinContinuation.canPause(
                    SUCCESSOR && e.arena, validity, plan.issuedAt(), plan.leaseTicks(), now, rejoin.logged, pinned)
                    && current(plan, now - 1, issuer, e.captain, focus, e.target, team.keySet())
                    && invalid(level, e, team, now) == null) {
                rejoin.successor = new OpenReloadRejoinContinuation(plan.issuedAt(), now, issuer, team.keySet());
                updateRejoin(level, e, team, map, now); // expiry branch cannot publish a move
                if (rejoin != null) {
                    var paused = rejoin;
                    rejoin = null;
                    end(level, e, reason); // revoke ALL orders, shot hands and cover receipts
                    rejoin = paused; // only the original request, with moveTick invalidated
                    retryAt = now + 1;
                    return false;
                }
            }
            if (reason == null && rejoin != null && rejoin.successor != null
                    && !acceptsSuccessor(e, team, pinned)) reason = "successor_invalid";
            if (reason == null && rejoin != null) {
                updateRejoin(level, e, team, map, now);
                if (rejoin != null) return false; // No rotation, new open lease or extra during movement.
                reason = "return_replan"; // Do not execute the old duty at the new position this tick.
            }
            if (reason == null) {
                var reserve = understudy.order();
                if (reserve != null && (pinned || !reserve.valid(e.captain, e.target, now)))
                    finishUnderstudy(level, e, now, pinned ? "pressure" : "deadline");
                if (plan.phase() == HOLD_FIRE && exposure == null) {
                    if (open != null && updateOpen(level, e, team, map, seen, now)) return false;
                    reviewHold(level, e, team, map, seen, now);
                }
                return false;
            }
            end(level, e, reason);
            retryAt = now + 1;
        }
        if (exposure != null) return false; // The only surviving action is the bounded unarmed return.
        var pending = preparation.order();
        if (pending != null && (!pending.valid(e.captain, e.target, now) || !pending.linked().equals(team.keySet())
                || pinned)) {
            if (rejoin != null) endRejoin(level, e, rejoin, "preparation_invalid", now);
            finishPreparation(level, e, now, pinned ? "pressure" : "deadline_roster_or_focus", false);
            return false;
        }
        // A bounded lateral deployment may occupy an empty command window, never an ongoing
        // fire/move/recovery/preparation lease. Stationary members keep ordinary self-defence.
        if (plan == null && pending == null && understudy.order() == null && prepareAborted != now
                && rejoin == null && recoveryEnded != now && reliefArrival == null && evading.isEmpty()
                && (open == null || open.active() == null) && watches.isEmpty() && awaitingRearm.isEmpty()
                && !station.deploying(now) && e.openLine.deploy(level, e, now)) return false;
        if (now < retryAt) {
            if (rejoin != null) {
                updateRejoin(level, e, team, map, now);
                return false;
            }
            recovering = recoveryReload = e.target.equals(noFireFocus);
            return recovering;
        }
        retryAt = now + NoPlanWindow.RETRY;
        var field = new CoverField(level, map);
        var choices = new HashMap<UUID, Candidate>();
        var samples = new ArrayList<Member>();
        var candidates = new LinkedHashMap<UUID, String>();
        var rows = TacticalTrace.enabled() ? new LinkedHashMap<UUID, Reading>() : null;
        // A verified arrival buys a single stationary evaluation before another sprint can take priority.
        boolean inspectArrival = reliefArrival != null && now <= reliefUntil && e.target.equals(reliefFocus)
                && team.containsKey(reliefArrival);
        if (!inspectArrival) reliefArrival = null;
        int[] segments = defensive || pinned || pending != null || inspectArrival ? null : e.cover.segments(map);
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            var gun = sample(level, e, m, p, now, g);
            var lanes = rows == null ? null : new Lanes();
            var contact = new Contact(e.target.toString(), distance(p.position(), seen),
                    direct(level, e, m, p, lanes == null ? null : lanes::direct),
                    pressure(level, e, m, p, now, lanes == null ? null : lanes::area) != null,
                    false, now < m.hurtUntil, m.nearMissStress);
            samples.add(new Member(m.id.toString(), m.role, Math.clamp(SquadTactics.health(p), .0001, 1), gun,
                    contact, protectedHere(field, p, e.cover.threats), m.lastAdvanceAt, segments == null ? Map.of()
                    : forward(level, e, m, p, map, field, segments, seen, gun, now, choices)));
            if (!pinned && m.peek == null && m.reloadStarted < 0 && operable(m, g)
                    && TeamReadinessPolicy.candidate(samples.getLast(), fit(p), !raised(m, g) || !still(m, p)
                    || pending != null && pending.guns().containsKey(m.id) && !g.canFire(),
                    g.shootCooldownMs(), m.nextShot - now, m.relocateUntil - now))
                candidates.put(m.id, g.gunId().toString());
            if (rows != null) {
                rows.put(m.id, reading(e, m, p, now, g, gun, lanes, samples.getLast().hardCover()));
                if (lanes.center == Lane.BLOCK && (now % 20 == 0 || gun.live() && lanes.direct == Lane.PASS))
                    TacticalTrace.log(level, e, m, "TEAM_DIRECT_SAMPLE", "center", lanes.center, "upper", lanes.upper);
            }
        }
        if (inspectArrival) samples.sort(Comparator.comparing(s -> !s.id().equals(reliefArrival.toString())));
        var result = decision(e.captain.toString(), now, defensive || pending != null ? Posture.DEFENSIVE : Posture.FREE,
                pinned, samples, true);
        if (result.plan().isPresent()) finishPreparation(level, e, now, "hold_ready", true);
        plan = result.plan().orElse(null);
        attempts++;
        if (rows != null) {
            for (var m : e.members.values()) if (!team.containsKey(m.id)) {
                var p = SquadManager.loaded(level, e, m.id);
                if (p != null) rows.put(m.id, reading(e, m, p, now, TaczGunAdapter.snapshot(p).orElse(null), null, new Lanes(), false));
            }
            traceDecision(level, e, now, result.reason(), result, team.size(), rows);
        }
        boolean repeatedSilence = e.target.equals(noFireFocus);
        noFireFocus = plan == null ? e.target : null;
        if (plan == null) {
            if (rejoin != null) updateRejoin(level, e, team, map, now);
            if (pending != null) {
                if (!candidates.entrySet().containsAll(pending.guns().entrySet())) {
                    if (rejoin != null) endRejoin(level, e, rejoin, "preparation_invalid", now);
                    finishPreparation(level, e, now, "gun_pose_or_lane_lost", false);
                } else retryAt = now + 1;
                return false;
            }
            if (preparation.grant(result.status(), e.captain, e.target, team.keySet(), candidates, seen,
                    e.cover.visualTick(e.target), now)) {
                var granted = preparation.order();
                if (rejoin != null && granted.guns().containsKey(rejoin.member))
                    endRejoin(level, e, rejoin, "preparation_conflict", now);
                retryAt = now + 1;
                for (var id : granted.guns().keySet()) e.members.get(id).aimSince = -1;
                TacticalTrace.log(level, e, e.members.get(e.captain), "TEAM_PREPARE_GRANT", "focus", granted.focus(),
                        "start", now, "until", now + TeamReadinessPolicy.TICKS, "observedAt", granted.observedAt(),
                        "area", granted.area(), "members", granted.guns().keySet());
                return false;
            }
            // Keep the normal planner's retry cadence; never launch local recovery during a paused return.
            if (rejoin != null) return false;
            if (repeatedSilence && !inspectArrival && tryRecovery(level, e, team, map, field, seen, samples, result, defensive, now))
                return false;
            opening = null;
            if (result.status() == TeamPhasePlanner.Status.NO_ACTIVE_FIRE) {
                refusedAt = now;
                opening = new OpeningWindow(e.captain, e.target, now);
            }
            recovering = recoveryReload = true;
            TacticalTrace.log(level, e, e.members.get(e.captain), "TEAM_RECOVERY", "reason", result.reason(),
                    "members", team.size(), "attempts", attempts);
            return true;
        }
        opening = null;
        boolean changedFocus = !e.target.equals(focus);
        if (inspectArrival) reliefUntil = -1;
        issuer = e.captain;
        focus = e.target;
        if (open != null) plan = prepareSuppression(level, e, team, map, field, seen, now);
        for (var sample : samples) bands.put(UUID.fromString(sample.id()), sample.gun().band());
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            if (m.peek != null) m.peek.cancel(level, e, m, p, now, "team_phase", false);
            else GunnerBrain.stop(m, p);
            boolean prepared = pending != null && Objects.equals(pending.guns().get(m.id), m.weapon)
                    && pending.guns().containsKey(m.id);
            if (changedFocus && !prepared || pending != null && !prepared) m.aimSince = -1;
            weapons.put(m.id, m.weapon);
            if (order(m.id).duty() == MOVE) {
                var c = choices.get(m.id);
                if (c == null || !CoverCoordinator.reserve(level, e, m, c.id(), c.hide(), now)) {
                    end(level, e, "reservation_failed");
                    return false;
                }
                reserved.put(m.id, c);
            }
        }
        boolean noReload = team.keySet().stream().noneMatch(id -> e.members.get(id).reloadStarted >= 0)
                && samples.stream().noneMatch(s -> s.gun().reloading());
        if (!pinned && pending == null && noReload && understudy.grantUnderstudy(plan, issuer, focus, team.keySet(),
                candidates, seen, e.cover.visualTick(e.target), now)) {
            var reserve = understudy.order();
            var m = e.members.get(reserve.guns().keySet().iterator().next());
            m.aimSince = -1;
            TacticalTrace.log(level, e, m, "TEAM_PREPARE_GRANT", "mode", "UNDERSTUDY", "plan", plan.issuedAt(),
                    "start", now, "until", now + TeamReadinessPolicy.TICKS, "observedAt", reserve.observedAt(),
                    "focus", focus, "members", reserve.guns().keySet());
        }
        // A fresh plan cannot yet have a completed tick of fixed fire. Only reviewHold may
        // publish a sortie, after rechecking the live floor and the current firing receipts.
        boolean waiting = plan.phase() == HOLD_FIRE && understudy.order() == null && noReload
                && plan.assignments().values().stream().noneMatch(a -> a.duty() == RELOAD);
        // Do not steer the planner or manufacture a suppressor. The freshly published duty
        // must already be non-fire, and the other members must own the entire floor.
        if (rejoin != null && rejoin.successor != null) {
            if (!waiting || plan.issuedAt() != now || !acceptsSuccessor(e, team, pinned)
                    || !current(plan, now, issuer, e.captain, focus, e.target, team.keySet())
                    || invalid(level, e, team, now) != null)
                endRejoin(level, e, rejoin, "successor_ineligible", now);
            else {
                rejoin.successor = rejoin.successor.bind(plan, now, e.captain, team.keySet(),
                        rejoin.member, rejoin.focus, pinned);
                updateRejoin(level, e, team, map, now);
            }
        }
        TacticalTrace.log(level, e, e.members.get(issuer), "TEAM_PHASE", "plan", now, "phase", plan.phase(),
                "until", now + plan.leaseTicks(), "minimumFire", plan.minimumFire(), "members", team.size(), "movers", reserved.size(),
                "attempts", attempts, "offers", 0, "offerGate", plan.phase() != HOLD_FIRE ? "NOT_HOLD" : waiting ? "WAIT_RECEIPT" : "BUSY");
        for (var id : team.keySet()) {
            var a = order(id);
            TacticalTrace.log(level, e, e.members.get(id), "TEAM_ASSIGN", "plan", now, "duty", a.duty(),
                    "profile", a.profile(), "sector", a.sector(), "minimumRounds", a.minimumRounds(), "sortie", id.equals(extra),
                    "reliefWindow", a.destination().map(Destination::reliefWindow).orElse(false),
                    "understudy", understudy.order() != null && understudy.order().guns().containsKey(id),
                    "feet", a.destination().map(Destination::feet).orElse(null), "eta", a.destination().map(Destination::etaTicks).orElse(0));
        }
        return false;
    }

    private boolean earlyTransfer(Encounter e, Encounter.Member m, Pillager p, long now) {
        if (e.target == null || e.playerMode() || e.rival == null) return false;
        var report = e.cover.observed(e.target, now, FRESH);
        return report != null && noPlan.earlyTransfer(now, e.captain, e.target, e.command,
                p.getEyePosition().distanceTo(new Vec3(report.x(), report.y(), report.z())),
                FireControl.range(m.role, e.environment));
    }

    private boolean baseGunFree(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!(noPlan.allows(now, e.captain, e.target, e.command) || earlyTransfer(e, m, p, now)) || !longGuns.hasRoom(m.id)
                || m.role.needsWarningShot() && !m.warned || m.defence.aimSince >= 0) return false;
        var captain = SquadManager.loaded(level, e, e.captain);
        if (captain == null || !captain.isAlive() || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p)))
            return false;
        var directive = e.directiveFor(now, true);
        return directive == null || directive.baseOfFireRoles().contains(m.role)
                && !directive.maneuverRoles().contains(m.role);
    }

    private boolean offer(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map, CoverField field,
                          UUID id, long now) {
        var entry = TeamExposureDirector.entry(id, focus, team.keySet(), personal, now);
        exposure = TeamExposureDirector.offer(level, e, e.members.get(id), team.get(id), map, field, plan, entry, now);
        if (exposure == null) return false;
        extra = id;
        plan = TeamExposureDirector.publish(plan, id.toString());
        return true;
    }

    // OPEN_RELOAD is an overlay, never a new source of formal fire or a cover reservation.
    boolean openReloading(UUID id) { return open != null && open.blocksFire(id); }
    boolean rejoining(UUID id) { return rejoin != null && rejoin.member.equals(id); }

    boolean startReserved(UUID id, long now) {
        return openReloading(id) && !open.active().started() && open.active().start() == now;
    }

    static final class OpenShots {
        int ticks, firedTicks, suppression, direct;
        private long last = -1;

        void reset() { ticks = firedTicks = suppression = direct = 0; last = -1; }

        boolean record(Lease lease, UUID id, long now, Assignment duty, FireControl.Outcome result, String intent) {
            if (lease == null || !lease.started() || now < lease.start() || now >= lease.until()
                    || !lease.coverers().contains(id) || lease.requester().equals(id) || !fired(result)
                    || duty == null || !duty.sector().equals(lease.focus().toString())) return false;
            if (duty.duty() == SUPPRESS && "SUPPRESSIVE_BURST".equals(intent)) suppression++;
            else if (duty.duty() == AIMED_FIRE && "AIMED_FIRE".equals(intent)) direct++;
            else return false;
            if (last != now) { firedTicks++; last = now; }
            return true;
        }
    }

    static long openReady(boolean unlocked, boolean canFire, long cooldownMs, long nextShot, long now) {
        if (!unlocked || cooldownMs < 0 || now < 0 || canFire != (cooldownMs == 0)) return -1;
        long wait = cooldownMs / 50 + (cooldownMs % 50 == 0 ? 0 : 1);
        return Math.max(wait, nextShot <= now ? 0 : nextShot - now);
    }

    private static OpenReloadPolicy.Gun openGun(Encounter.Member m, Pillager p, TaczGunAdapter.State g) {
        if (!ammo(g)) return null;
        var id = g.gunId().toString();
        return new OpenReloadPolicy.Gun(id, Perception.classify(id), g.magazine(), g.capacity(), g.chambered(),
                g.reloading(), id.equals(m.weapon) && !m.needsDraw && g.drawCooldownMs() == 0 && !g.bolting()
                && !g.needsBolt() && TaczGunAdapter.unlocked(p));
    }

    private static OpenReloadPolicy.Condition condition(Encounter.Member m, Pillager p,
                                                         OpenReloadPolicy.Gun gun, long now) {
        return new OpenReloadPolicy.Condition(p.isAlive(), SquadTactics.health(p), now < m.hurtUntil,
                m.nearMissStress, gun);
    }

    /** Prove absence over a superset of the original dry graph, not its truncated candidate list.
     * On flat ground both primary standing rays stay in y+1; SAFE needs a cardinal first blocker.
     * A possible hide with no confirmed path is unknown, never evidence in favour of this channel. */
    static HardCover localCover(CoverTactics.Field field, TerrainMap map, Foot start, List<Point> threats,
                                java.util.function.Predicate<Foot> reaches) {
        if (threats.isEmpty() || !field.walkable(start)) return HardCover.UNCHECKED;
        var here = CoverTactics.assess(field, start, threats);
        if (here.status() == CoverTactics.Status.SAFE) return HardCover.HERE;
        if (here.reason() == CoverTactics.Reason.UNKNOWN || Math.floor(threats.getFirst().y()) != start.y() + 1)
            return HardCover.UNCHECKED;
        int r = CoverField.MAX_TRAVEL;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (dx * dx + dz * dz > r * r) continue;
            int x = start.x() + dx, z = start.z() + dz, y = start.y() + 1;
            int col = x - map.originX(), row = z - map.originZ();
            if (!map.ground(col, row)) continue;
            if (map.height(col, row) != start.y() || !field.known(x + 1, y, z) || !field.known(x - 1, y, z)
                    || !field.known(x, y, z + 1) || !field.known(x, y, z - 1)) return HardCover.UNCHECKED;
            if (!field.hard(x + 1, y, z) && !field.hard(x - 1, y, z)
                    && !field.hard(x, y, z + 1) && !field.hard(x, y, z - 1)) continue;
            var f = new Foot(x, start.y(), z);
            var result = CoverTactics.assess(field, f, threats);
            if (result.reason() == CoverTactics.Reason.UNKNOWN) return HardCover.UNCHECKED;
            if (result.status() == CoverTactics.Status.SAFE)
                return reaches.test(f) ? HardCover.REACHABLE : HardCover.UNCHECKED;
        }
        return HardCover.UNAVAILABLE;
    }

    private static HardCover openCover(CoverField field, TerrainMap map, Pillager p, List<Point> threats) {
        if (protectedHere(field, p, threats)) return HardCover.HERE;
        return localCover(field, map, foot(p), threats, hide -> {
            var end = new BlockPos(hide.x(), hide.y(), hide.z());
            var path = p.getNavigation().createPath(end, 0);
            return path != null && path.canReach() && path.getNodeCount() > 0
                    && end.equals(path.getNodePos(path.getNodeCount() - 1));
        });
    }

    /** A straight, flat corridor only. Inflate the footprint by half the sampling stride so diagonal
     * shoulders and intervening cells are checked too. Never let vanilla choose an unchecked detour. */
    static boolean clearRetreat(XZ from, XZ goal, List<Point> threats, double halfWidth,
                                java.util.function.BiPredicate<Integer, Integer> clear) {
        if (from == null || goal == null || threats.isEmpty() || !(halfWidth > 0 && halfWidth <= 1)) return false;
        double dx = goal.x() - from.x(), dz = goal.z() - from.z();
        double length = Math.hypot(dx, dz);
        if (!(length <= OpenReloadPolicy.MAX_TRAVEL)) return false;
        for (var threat : threats) {
            double x = from.x() - threat.x(), z = from.z() - threat.z();
            if (FocusPolicy.immediateThreat(Math.hypot(x, z)) || x * dx + z * dz < 0) return false;
        }
        int steps = Math.max(1, (int) Math.ceil(length * 4));
        double pad = halfWidth + .125;
        for (int i = 0; i <= steps; i++) {
            double x = from.x() + dx * i / steps, z = from.z() + dz * i / steps;
            for (int cx = (int) Math.floor(x - pad); cx <= Math.floor(x + pad); cx++)
                for (int cz = (int) Math.floor(z - pad); cz <= Math.floor(z + pad); cz++)
                    if (!clear.test(cx, cz)) return false;
        }
        return true;
    }

    private boolean openPath(ServerLevel level, Encounter e, CoverField field, Map<UUID, Pillager> team,
                             Pillager p, XZ from, XZ goal, long now) {
        if (!p.onGround() || Math.abs(p.getY() - p.getBlockY()) > .01 || p.isPassenger() || p.isInWater()
                || goal == null || p.isOnFire() || !p.getNavigation().isDone()) return false;
        var corridor = p.getBoundingBox().expandTowards(goal.x() - from.x(), 0, goal.z() - from.z()).inflate(12);
        if (!level.getEntitiesOfClass(PrimedTnt.class, corridor, t -> HazardSensor.liveCharge(t.isAlive(), t.getFuse())).isEmpty()
                || !level.getEntitiesOfClass(MinecartTNT.class, corridor, t -> t.isPrimed() && t.isAlive()).isEmpty()) return false;
        var checked = new HashSet<Foot>();
        var captain = team.get(e.captain);
        return clearRetreat(from, goal, e.cover.threats, p.getBbWidth() / 2, (x, z) -> {
            var f = new Foot(x, p.getBlockY(), z);
            if (!checked.add(f)) return true;
            var pos = CoverField.center(f);
            if (!field.walkable(f) || !HazardSensor.cool(level, BlockPos.containing(pos))
                    || !SquadManager.get(level).occupancy.free(e.id, p.getUUID(), null, f, now)
                    || !level.noCollision(p, p.getBoundingBox().move(pos.subtract(p.position())))) return false;
            // The cell centre may be sqrt(.5) away from the actual position. Keep that margin.
            for (var ally : team.values()) if (ally != p && (p == captain || ally == captain)) {
                double d = pos.distanceTo(ally.position()) + .71;
                if (!SquadCoordinationPolicy.inCommandRange(true, d * d)) return false;
            }
            return true;
        });
    }

    private OpenReloadPolicy.Route openRoute(ServerLevel level, Encounter e, Map<UUID, Pillager> team,
                                              TerrainMap map, CoverField field, Pillager p, Point seen, long now) {
        var cover = openCover(field, map, p, e.cover.threats);
        var here = new XZ(p.getX(), p.getZ());
        var threat = new XZ(seen.x(), seen.z());
        var route = new OpenReloadPolicy.Route(cover, here, threat, false);
        var goal = open.active() == null ? route.goal() : open.active().goal();
        return cover == HardCover.UNAVAILABLE && openPath(level, e, field, team, p, here, goal, now)
                ? new OpenReloadPolicy.Route(cover, here, threat, true) : route;
    }

    /** Fully visible plains normally produce only AIMED_FIRE. Assign one real area gun *before*
     * publishing a new HOLD; never relabel an existing receipt or borrow the next plan's window. */
    static TeamPhasePlan withSuppressor(TeamPhasePlan hold, UUID requester, UUID shooter) {
        var duty = hold.assignments().get(shooter.toString());
        var low = hold.assignments().get(requester.toString());
        if (hold.phase() != HOLD_FIRE || low == null || duty == null || requester.equals(shooter)
                || duty.duty() != AIMED_FIRE || !duty.sector().equals(low.sector())
                || hold.assignments().values().stream().anyMatch(a -> a.duty() != AIMED_FIRE && a.duty() != OVERWATCH)
                || hold.assignments().values().stream().filter(Assignment::activeFire).count()
                - (low.activeFire() ? 1 : 0) < hold.minimumFire()) return hold;
        var orders = new TreeMap<>(hold.assignments());
        orders.put(shooter.toString(), new Assignment(SUPPRESS, STATIONARY, Optional.empty(), duty.sector(), 6));
        return new TeamPhasePlan(HOLD_FIRE, hold.issuedAt(), hold.leaseTicks(), hold.minimumFire(), orders);
    }

    private UUID lowMember(Encounter e, Map<UUID, Pillager> team, long now) {
        var low = new ArrayList<UUID>();
        for (var entry : team.entrySet()) {
            var p = entry.getValue();
            var m = e.members.get(entry.getKey());
            if (m.reloadStarted >= 0 || m.peek != null || now < m.coverAfter || now < m.hurtUntil
                    || now < m.relocateUntil || pinned(m, now) || !still(m, p) || watches.containsKey(m.id) || awaitingRearm.containsKey(m.id)
                    || !(SquadTactics.health(p) > MovementThreatPolicy.LOW_HEALTH)) continue;
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (!operable(m, g) || g.shootCooldownMs() != 0 || g.magazine() >= g.capacity()
                    || 3L * g.loadedRounds() > g.capacity() || !openGun(m, p, g).low()) continue;
            low.add(m.id);
        }
        return low.isEmpty() ? null : low.get(Math.floorMod(openCursor, low.size()));
    }

    private TeamPhasePlan prepareSuppression(ServerLevel level, Encounter e, Map<UUID, Pillager> team,
                                             TerrainMap map, CoverField field, Point seen, long now) {
        if (plan.phase() != HOLD_FIRE || !team.keySet().equals(e.maneuverRoster()) || now < e.threatUntil
                || plan.assignments().values().stream().anyMatch(a -> a.duty() == RELOAD || a.duty() == SUPPRESS)) return plan;
        var low = lowMember(e, team, now);
        if (low == null || !openRoute(level, e, team, map, field, team.get(low), seen, now).safe()) return plan;
        UUID best = null;
        int rounds = 0;
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (m.reloadStarted >= 0 || !ammo(g) || g.reloading()) return plan;
            if (m.id.equals(low) || order(m.id).duty() != AIMED_FIRE || !g.canFire() || !operable(m, g)
                    || !still(m, p) || now < m.hurtUntil || pinned(m, now) || now < m.relocateUntil
                    || Perception.classify(g.gunId().toString()) == WeaponCategory.UNKNOWN
                    || !(SquadTactics.health(p) > MovementThreatPolicy.LOW_HEALTH)
                    || g.loadedRounds() <= rounds || g.loadedRounds() < TeamPhasePlanner.supportBudget(g.capacity(), 20) + 1
                    || FireControl.burstLimit(m.role, true, 2) < 2 || pressure(level, e, m, p, now) == null) continue;
            best = m.id;
            rounds = g.loadedRounds();
        }
        return best == null ? plan : withSuppressor(plan, low, best);
    }

    private OpenReloadPolicy.Frame openFrame(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map,
                                              Point seen, UUID id, long now) {
        var m = e.members.get(id);
        var p = team.get(id);
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        var gun = openGun(m, p, g);
        var command = e.squadCommand;
        var captain = team.get(e.captain);
        var support = new HashMap<UUID, OpenReloadPolicy.Support>();
        boolean free = !emergency && !e.withdrawing() && now >= e.threatUntil && extra == null && exposure == null
                && recoveryMove.active() == null && preparation.order() == null && understudy.order() == null
                && team.keySet().equals(e.maneuverRoster()) && !e.paused() && !e.waiting() && prepareAborted != now;
        boolean empty = team.keySet().equals(e.maneuverRoster()) && ammo(g) && g.loadedRounds() == 0;
        for (var entry : team.entrySet()) {
            var other = entry.getKey();
            if (id.equals(other)) continue;
            var ally = entry.getValue();
            var actor = e.members.get(other);
            var a = order(other);
            var state = TaczGunAdapter.snapshot(ally).orElse(null);
            empty &= ammo(state) && state.loadedRounds() == 0;
            if (!ammo(state) || state.reloading() || actor.reloadStarted >= 0 || actor.peek != null) free = false;
            if (a == null || !a.activeFire() || !operable(actor, state) || state.loadedRounds() <= 0
                    || shotHands.get(other) != ally.getMainHandItem() || !state.gunId().toString().equals(weapons.get(other))
                    || actor.role.needsWarningShot() && !actor.warned || now < actor.relocateUntil || pinned(actor, now)
                    || evading.contains(other) || !still(actor, ally) || ally.getDeltaMovement().horizontalDistanceSqr() >= .003) continue;
            boolean posed = a.duty() == SUPPRESS ? raised(actor, state) && actor.aimSince >= 0 && actor.aimSince <= now
                    : settledAim(e, actor, state, now);
            boolean lane = a.duty() == SUPPRESS ? pressure(level, e, actor, ally, now) != null : direct(level, e, actor, ally);
            var weapon = openGun(actor, ally, state);
            long ready = openReady(weapon.functional(), state.canFire(), state.shootCooldownMs(), actor.nextShot, now);
            support.put(other, new OpenReloadPolicy.Support(condition(actor, ally, weapon, now), posed, lane, ready, shots.get(other)));
        }
        boolean valid = command != null && command.activeFor(e.captain, now) && command.squadId().equals(e.id)
                && current(plan, now, issuer, e.captain, focus, e.target, team.keySet()) && e.cover.knows(e.target, now);
        var gate = new OpenReloadPolicy.Gate(command == null ? null : command.id(), e.target, valid,
                captain != null && captain.isAlive() && e.members.get(e.captain).role == Role.CAPTAIN, free, empty, plan);
        boolean ready = operable(m, g) && g.shootCooldownMs() == 0 && g.magazine() < g.capacity()
                && m.reloadStarted < 0 && reloadClaim != now && still(m, p);
        return new OpenReloadPolicy.Frame(now, gate, id, condition(m, p, gun, now), !p.isNoAi() && !p.isSprinting()
                && m.peek == null && !pinned(m, now) && now >= m.relocateUntil && now >= m.coverAfter, ready,
                openRoute(level, e, team, map, new CoverField(level, map), p, seen, now), support);
    }

    /** Called once, before pollReload and before any member can write this tick's shots. */
    private boolean updateOpen(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map, Point seen, long now) {
        Lease lease = open.active();
        if (lease == null) {
            long age = now - plan.issuedAt();
            if (age < 1 || age % 3 != 1 || plan.leaseTicks() - age < OpenReloadPolicy.MIN_WINDOW
                    || extra != null || understudy.order() != null || plan.assignments().values().stream()
                    .anyMatch(a -> a.duty() == RELOAD)) return false;
            UUID id = lowMember(e, team, now);
            if (id == null) return false;
            openCursor++;
            var m = e.members.get(id);
            var p = team.get(id);
            var frame = openFrame(level, e, team, map, seen, id, now);
            var decision = open.request(frame);
            TacticalTrace.log(level, e, m, "OPEN_RELOAD_REQUEST", "command", frame.gate().commandId(), "plan", plan.issuedAt(),
                    "requester", id, "cover", frame.route().cover(), "safe", frame.route().safe(), "gun", frame.mover().gun(),
                    "minimumFire", plan.minimumFire(), "candidates", frame.support().keySet(), "decision", decision,
                    "request", open.active() == null ? null : open.active().requestId());
            if (decision != OpenReloadPolicy.Decision.GRANTED) return false;
            lease = open.active();
            openShots.reset();
            var hand = p.getMainHandItem();
            TacticalTrace.log(level, e, m, "OPEN_RELOAD_GRANT", "command", lease.commandId(), "request", lease.requestId(),
                    "requester", id, "plan", plan.issuedAt(), "coverers", lease.coverers(), "standoff", lease.startRange(),
                    "target", lease.targetRange(), "goal", lease.goal(), "deadline", lease.until(), "started", false);
            lower(m, p);
            reloadClaim = now;
            if (p.getMainHandItem() != hand || !FireControl.startOpenReload(level, e, m, p, now)) {
                cancelOpen(level, e, "START_FAILED");
                return true;
            }
            // A TaCZ event may synchronously invalidate this plan/command.
            if (open == null || open.active() != lease) return true;
            watches.put(id, new ReloadWatch(lease, hand, frame.mover().gun(),
                    new OpenReloadRejoinPolicy.XZ(frame.route().position().x(), frame.route().position().z()),
                    new OpenReloadRejoinPolicy.XZ(frame.route().threat().x(), frame.route().threat().z()),
                    FireControl.range(m.role, e.environment)));
            shots.remove(id);
            shotHands.remove(id);
            aimedBursts.remove(id);
        }
        var p = team.get(lease.requester());
        var watch = watches.get(lease.requester());
        if (watch == null || p == null || watch.hand() != p.getMainHandItem()) {
            end(level, e, "stack_or_owner_changed");
            return true;
        }
        var frame = openFrame(level, e, team, map, seen, lease.requester(), now);
        var result = open.tick(lease.requestId(), frame);
        if (result != OpenReloadPolicy.Decision.MOVE) {
            finishOpen(level, e, lease, result.name());
            if (result != OpenReloadPolicy.Decision.COMPLETED && order(lease.requester()).activeFire())
                end(level, e, "open_reload_ended");
            return true;
        }
        moveTick = now;
        awaitingRearm.put(lease.requester(), watch.hand());
        openShots.ticks++;
        return true;
    }

    private void executeOpen(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var lease = open.active();
        var watch = watches.get(m.id);
        var state = TaczGunAdapter.snapshot(p).orElse(null);
        if (now != moveTick || !lease.started() || watch == null || watch.hand() != p.getMainHandItem()
                || state == null || !state.reloading() || !state.gunId().toString().equals(watch.before().weapon())
                || state.capacity() != watch.before().capacity() || !ammo(state) || !TaczGunAdapter.unlocked(p)
                || !p.isAlive() || p.isNoAi() || !(SquadTactics.health(p) > MovementThreatPolicy.LOW_HEALTH)
                || now < e.threatUntil || now < m.relocateUntil || now < m.coverAfter || m.peek != null
                || e.squadCommand == null || !e.squadCommand.activeFor(e.captain, now)
                || !lease.commandId().equals(e.squadCommand.id()) || now < m.hurtUntil || pinned(m, now)) {
            cancelOpen(level, e, "execution_interrupted");
            return;
        }
        var goal = lease.goal();
        double remaining = Math.hypot(goal.x() - p.getX(), goal.z() - p.getZ());
        if (lease.travelled() + remaining > OpenReloadPolicy.MAX_TRAVEL || lease.travelled() + 1 >= OpenReloadPolicy.MAX_TRAVEL) {
            cancelOpen(level, e, "travel_budget");
            return;
        }
        lower(m, p);
        // One-tick direct steering; no path survives loss of the lease and no RUN/sprint override.
        if (WALK) p.getMoveControl().setWantedPosition(goal.x(), p.getY(), goal.z(), MovementState.WALK.speedMultiplier());
        TacticalTrace.log(level, e, m, "OPEN_RELOAD_TICK", "command", lease.commandId(), "request", lease.requestId(),
                "requester", m.id, "plan", plan.issuedAt(), "coverers", lease.coverers(), "deadline", lease.until(),
                "movement", OPEN_STARTUP.forEncounter(e.arena), "pos", p.position(), "remaining", remaining,
                "progress", lease.travelled(), "sprint", p.isSprinting(), "aiming", state.aiming(), "reloading", state.reloading(),
                "weapon", state.gunId(), "sameStack", true, "navActive", !p.getNavigation().isDone(),
                "drawMs", state.drawCooldownMs(), "speedIntent", WALK ? MovementState.WALK.speedMultiplier() : 0,
                "tactical", state.tacticalReload(), "phaseMs", state.reloadRemainingMs(), "magazine", state.magazine(),
                "chambered", state.chambered(), "canFire", state.canFire(), "shootMs", state.shootCooldownMs());
    }

    void cancelOpen(ServerLevel level, Encounter e, String reason) {
        if (open == null || open.active() == null) return;
        var lease = open.active();
        open.cancel();
        finishOpen(level, e, lease, reason);
    }

    private void finishOpen(ServerLevel level, Encounter e, Lease lease, String reason) {
        moveTick = -1;
        var m = e.members.get(lease.requester());
        var p = SquadManager.loaded(level, e, lease.requester());
        if (p != null && m != null && !emergency && !evading.contains(m.id)) {
            if (WALK && lease.started()) p.getMoveControl().setWantedPosition(p.getX(), p.getY(), p.getZ(), 0);
            GunnerBrain.stop(m, p);
            lower(m, p);
        }
        TacticalTrace.log(level, e, m, "OPEN_RELOAD_END", "command", lease.commandId(), "request", lease.requestId(),
                "requester", lease.requester(), "reason", reason, "coverers", lease.coverers(), "deadline", lease.until(),
                "plan", plan == null ? null : plan.issuedAt(), "started", lease.started(), "blocked", openReloading(lease.requester()),
                "progressAtLastMove", lease.travelled(), "pos", p == null ? null : p.position(), "ticks", openShots.ticks,
                "shotTicks", openShots.firedTicks, "suppressionShots", openShots.suppression, "directShots", openShots.direct,
                "reloading", p == null || "tick_exception".equals(reason) ? null
                        : TaczGunAdapter.snapshot(p).map(TaczGunAdapter.State::reloading).orElse(null));
    }

    /** Observe the physical reload after an early tactical stop. No new movement or fire authority. */
    private void observeOpenReloads(ServerLevel level, Encounter e, long now) {
        var it = watches.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var id = entry.getKey();
            if (openReloading(id)) continue;
            var watch = entry.getValue();
            var m = e.members.get(id);
            var p = SquadManager.loaded(level, e, id);
            boolean same = m != null && p != null && p.getMainHandItem() == watch.hand();
            var state = same ? TaczGunAdapter.snapshot(p).orElse(null) : null;
            var gun = state == null ? null : openGun(m, p, state);
            boolean matched = gun != null && gun.weapon().equals(watch.before().weapon())
                    && gun.capacity() == watch.before().capacity();
            if (matched && gun.reloading()) continue;
            boolean gained = matched && gun.loaded() > watch.before().loaded();
            // Ordinary successful feeds retain the normal service/poll order. Only a return
            // candidate below can consume its own completed feed before the four-tick poll.
            if (!matched && m != null && p != null && m.reloadStarted == watch.lease().start())
                FireControl.observedReload(level, e, m, p, now, state);
            // A range hint from the last observed point, NOT a new LOS query or fire authorization.
            var seen = e.target == null ? null : e.cover.observed(e.target, now, FRESH);
            var duty = order(id);
            TacticalTrace.log(level, e, m, "OPEN_RELOAD_OBSERVED", "command", watch.lease().commandId(),
                    "request", watch.lease().requestId(), "requester", id, "sameStack", same, "before", watch.before().loaded(),
                    "after", gun == null ? null : gun.loaded(), "gained", gained, "elapsed", now - watch.lease().start(),
                    "matched", matched, "blocked", openReloading(id), "plan", plan == null ? null : plan.issuedAt(),
                    "duty", duty == null ? null : duty.duty(), "canFire", state == null ? null : state.canFire(),
                    "aiming", state == null ? null : state.aiming(), "pos", p == null ? null : p.position(),
                    "range", m == null ? null : FireControl.range(m.role, e.environment),
                    "sameFocus", watch.lease().focus().equals(e.target),
                    "observedXZ", seen == null || p == null ? null : distance(p.position(), seen));
            var observation = new RejoinObservation(watch.lease().commandId(), watch.lease().focus(), watch.lease().start());
            var activeCommand = e.squadCommand != null && e.squadCommand.activeFor(e.captain, now)
                    ? e.squadCommand.id() : null;
            if (p != null && m != null && duty != null && plan.phase() == HOLD_FIRE && duty.duty() != RELOAD
                    && !id.equals(extra) && observation.accepts(e.arena, WALK, same, gained, activeCommand,
                    e.target, rejoin == null ? null : rejoin.member, m.reloadStarted)) {
                if (m.reloadStarted == observation.started()) FireControl.observedReload(level, e, m, p, now, state);
                rejoin = new Rejoin(watch.lease().commandId(), watch.lease().requestId(), id, watch.lease().focus(),
                        watch.start(), watch.threat(), watch.hand(), watch.before().weapon(),
                        watch.before().loaded(), watch.weaponRange(), now);
                rejoin.last = new OpenReloadRejoinPolicy.XZ(p.getX(), p.getZ());
                shots.remove(id);
                shotHands.remove(id);
                coverShots.remove(id);
                TacticalTrace.log(level, e, m, "OPEN_RELOAD_RETURN_REQUEST", "command", rejoin.command,
                        "request", rejoin.request, "member", id, "focus", rejoin.focus, "start", rejoin.start,
                        "threat", rejoin.threat, "weaponRange", rejoin.weaponRange, "at", now);
            }
            it.remove();
        }
        // An interruption can be followed much later by an ordinary hard-cover reload. Do not
        // refund a retreat merely for cancelling it or equipping a different stack of the same ID.
        awaitingRearm.entrySet().removeIf(entry -> {
            UUID id = entry.getKey();
            if (openReloading(id)) return false;
            var m = e.members.get(id);
            if (m == null || !open.awaitingRearm(id)) return true;
            var p = SquadManager.loaded(level, e, id);
            if (p == null || p.getMainHandItem() != entry.getValue()) return false;
            var g = openGun(m, p, TaczGunAdapter.snapshot(p).orElse(null));
            open.observeRearmed(id, g);
            return !open.awaitingRearm(id); // Identity/capacity mismatch is not a refund.
        });
    }

    /** Only movement intent after a measured same-gun rearm. It never creates or reissues a fire duty. */
    private boolean acceptsSuccessor(Encounter e, Map<UUID, Pillager> team, boolean pinned) {
        return SUCCESSOR && e.arena && rejoin.successor.acceptsPlan(plan, e.captain, team.keySet(),
                rejoin.member, rejoin.focus, pinned);
    }

    private void updateRejoin(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map, long now) {
        var c = rejoin;
        var m = e.members.get(c.member);
        var p = team.get(c.member);
        if (m == null || p == null) { endRejoin(level, e, c, "UNFIT", now); return; }
        var state = TaczGunAdapter.snapshot(p).orElse(null);
        var gun = state == null ? null : openGun(m, p, state);
        boolean command = e.squadCommand != null && e.squadCommand.activeFor(e.captain, now)
                && c.command.equals(e.squadCommand.id()) && c.focus.equals(e.target);
        boolean same = p.getMainHandItem() == c.hand && gun != null
                && gun.weapon().equals(c.weapon) && gun.loaded() > c.beforeLoaded && !gun.reloading()
                && gun.functional() && p.isAlive();
        var next = SUCCESSOR && e.arena && c.successor != null && now > c.successor.expired() ? c.successor : null;
        UUID coverer = null;
        for (var entry : team.entrySet()) {
            var id = entry.getKey();
            var duty = order(id);
            var shooter = entry.getValue();
            var receipt = coverShots.get(id);
            if (plan == null || receipt == null || openReloading(id) || id.equals(extra)
                    || !receipt.covers(next, c.resumed, c.member, id, duty, c.focus, plan.issuedAt(), now)
                    || !shooter.isAlive() || shotHands.get(id) != shooter.getMainHandItem()) continue;
            var ally = e.members.get(id);
            var g = TaczGunAdapter.snapshot(shooter).orElse(null);
            if (ally != null && ally.reloadStarted < 0 && fit(shooter) && operable(ally, g)
                    && g.loadedRounds() > 0 && !g.reloading()) { coverer = id; break; }
        }
        boolean armed = coverer != null;
        var current = p == null ? null : new OpenReloadRejoinPolicy.XZ(p.getX(), p.getZ());
        if (current == null || !Double.isFinite(c.travelled)) {
            endRejoin(level, e, c, "UNFIT", now);
            return;
        }
        if (now > c.started) {
            c.travelled = OpenReloadRejoinPolicy.travelled(c.travelled, c.last, current);
            c.last = current;
        }
        boolean safe = map != null && command && same && state != null
                && c.travelled + Math.hypot(c.start.x() - current.x(), c.start.z() - current.z()) <= OpenReloadRejoinPolicy.MAX_TRAVEL
                && rejoinPath(level, e, team, new CoverField(level, map), p, c.start, now);
        var route = new OpenReloadRejoinPolicy.Route(c.start, current, c.threat, c.weaponRange);
        var gate = new OpenReloadRejoinPolicy.Gate(WALK && e.arena, command,
                e.captain != null && e.members.containsKey(e.captain)
                        && e.members.get(e.captain).role == Role.CAPTAIN && team.get(e.captain).isAlive(),
                p.isAlive() && SquadTactics.health(p) > MovementThreatPolicy.LOW_HEALTH
                        && now >= m.hurtUntil && m.reloadStarted < 0 && m.peek == null,
                p.onGround() && Math.abs(p.getY() - p.getBlockY()) <= .01,
                same, same, pinned(m, now), safe, armed);
        var decision = next == null ? OpenReloadRejoinPolicy.evaluate(c.started, now, c.travelled, gate, route)
                : next.decision(c.started, now, c.travelled, gate, route);
        if (c.successor != null && now > c.successor.expired()
                && c.successor.mayWait(c.resumed, c.started, now, c.travelled, gate, route)) {
            stopRejoin(level, e, c);
            if (plan == null) c.successor = c.successor.afterEmpty(now);
            if (plan == null || (now - plan.issuedAt()) % 8 == 0)
                traceSuccessor(level, e, c, plan == null ? "WAIT_NEW_PLAN" : "WAIT_NEW_COVER", now);
            return;
        }
        if (decision != OpenReloadRejoinPolicy.Decision.MOVING) {
            endRejoin(level, e, c, decision.name(), now);
            return;
        }
        if (c.successor != null && now == c.successor.expired()) {
            stopRejoin(level, e, c);
            traceSuccessor(level, e, c, "PLAN_EXPIRED", now);
            return;
        }
        if (c.successor != null && !c.resumed) {
            c.resumed = true;
            traceSuccessor(level, e, c, "RESUME_NEW_COVER", now, coverer);
        }
        c.moveTick = now;
        if (!c.logged) {
            c.logged = true;
            TacticalTrace.log(level, e, m, "OPEN_RELOAD_RETURN_START", "command", c.command, "request", c.request,
                    "member", c.member, "start", c.start, "pos", p.position(), "range", route.range(),
                    "weaponRange", c.weaponRange, "travelCap", OpenReloadRejoinPolicy.MAX_TRAVEL);
        }
        TacticalTrace.log(level, e, m, "OPEN_RELOAD_RETURN_TICK", "command", c.command, "request", c.request,
                "member", c.member, "pos", p.position(), "remaining", route.remaining(), "range", route.range(),
                "travelled", c.travelled, "armedCover", armed, "deadline", c.started + OpenReloadRejoinPolicy.MAX_TICKS);
    }

    private void traceSuccessor(ServerLevel level, Encounter e, Rejoin c, String reason, long now) {
        traceSuccessor(level, e, c, reason, now, null);
    }

    private void traceSuccessor(ServerLevel level, Encounter e, Rejoin c, String reason, long now, UUID coverer) {
        var receipt = coverer == null ? null : coverShots.get(coverer);
        TacticalTrace.log(level, e, e.members.get(c.member), "OPEN_RELOAD_RETURN_SUCCESSOR",
                "command", c.command, "request", c.request, "member", c.member, "reason", reason,
                "shooter", coverer, "support", receipt == null ? "NONE" : receipt.support(),
                "shotTick", receipt == null ? -1 : receipt.tick(),
                "oldPlan", c.successor.oldPlan(), "newPlan", plan == null || now == c.successor.expired() ? -1 : plan.issuedAt(),
                "travelled", c.travelled, "deadline", c.started + OpenReloadRejoinPolicy.MAX_TICKS);
    }

    private Pillager stopRejoin(ServerLevel level, Encounter e, Rejoin c) {
        c.moveTick = -1;
        var m = e.members.get(c.member);
        var p = SquadManager.loaded(level, e, c.member);
        if (p != null && m != null && !evading.contains(c.member) && !emergency) {
            p.getMoveControl().setWantedPosition(p.getX(), p.getY(), p.getZ(), 0);
            GunnerBrain.stop(m, p);
            lower(m, p);
        }
        return p;
    }

    private void endRejoin(ServerLevel level, Encounter e, Rejoin c, String reason, long now) {
        if (rejoin != c) return;
        rejoin = null;
        var p = stopRejoin(level, e, c);
        if (c.successor != null) traceSuccessor(level, e, c, reason, now);
        TacticalTrace.log(level, e, e.members.get(c.member), "OPEN_RELOAD_RETURN_END", "command", c.command, "request", c.request,
                "member", c.member, "reason", reason, "pos", p == null ? null : p.position(),
                "travelled", c.travelled, "elapsed", now - c.started);
    }

    // Pass the actual owner and active command, not caller-computed, easy-to-invert flags.
    record RejoinObservation(UUID command, UUID focus, long started) {
        boolean accepts(boolean arena, boolean walk, boolean sameStack, boolean gained, UUID activeCommand,
                        UUID target, UUID returningMember, long reloadStarted) {
            return focus != null && focus.equals(target) && started >= 0 && (reloadStarted < 0 || reloadStarted == started)
                    && mayStartRejoin(arena, walk, activeCommand != null, sameStack, gained, command, activeCommand,
                    returningMember != null);
        }
    }

    static boolean recentRejoinCover(UUID mover, UUID shooter, Long shot, long issuedAt, long now) {
        return mover != null && shooter != null && !mover.equals(shooter) && shot != null
                && issuedAt >= 0 && shot >= issuedAt && shot <= now && now - shot <= 8;
    }

    static boolean suppressionReceipt(String intent, FireControl.Outcome result) {
        return TeamExposureDirector.Intent.SUPPRESSIVE_BURST.name().equals(intent)
                && (result == FireControl.Outcome.SHOT || result == FireControl.Outcome.LAST_SHOT);
    }

    /** Called only for fixed, non-sortie fire. Direct fire cannot arm the original walk or expiry check. */
    record RejoinCover(long issued, long tick, TeamPhasePlan.Duty duty) {
        static RejoinCover observe(boolean successor, long issued, long tick, TeamPhasePlan.Duty duty,
                                   String intent, FireControl.Outcome result) {
            if (duty == SUPPRESS && suppressionReceipt(intent, result)
                    || successor && duty == AIMED_FIRE && TeamExposureDirector.Intent.AIMED_FIRE.name().equals(intent)
                    && (result == FireControl.Outcome.SHOT || result == FireControl.Outcome.LAST_SHOT))
                return new RejoinCover(issued, tick, duty);
            return null;
        }

        String support() { return duty == AIMED_FIRE ? "DIRECT_FIRE" : "SUPPRESSIVE_FIRE"; }

        boolean covers(OpenReloadRejoinContinuation next, boolean resumed, UUID mover, UUID shooter,
                       Assignment order, UUID focus, long plan, long now) {
            if (order == null || order.duty() != duty || !order.activeFire() || plan != issued
                    || !recentRejoinCover(mover, shooter, tick, plan, now)) return false;
            if (next == null) return duty == SUPPRESS;
            return next.roster().contains(shooter) && focus != null && order.sector().equals(focus.toString())
                    && next.acceptsReceipt(resumed, issued, tick, now);
        }
    }

    /** Pure gate used at the real post-reload observation point. No movement or fire is authorized here. */
    static boolean mayStartRejoin(boolean arena, boolean walk, boolean commandActive, boolean sameStack,
                                  boolean gained, UUID leaseCommand, UUID commandId, boolean alreadyReturning) {
        return arena && walk && commandActive && sameStack && gained && !alreadyReturning
                && leaseCommand != null && leaseCommand.equals(commandId);
    }

    private void runRejoin(Encounter.Member m, Pillager p, long now) {
        var c = rejoin;
        if (c == null || !c.member.equals(m.id) || now < 0 || now != c.moveTick) return;
        c.moveTick = -1; // Single-use intent; a second dispatch cannot replay this tick's decision.
        lower(m, p);
        p.getMoveControl().setWantedPosition(c.start.x(), p.getY(), c.start.z(), MovementState.WALK.speedMultiplier());
    }

    /** Reverse of the already-cleared open corridor, rechecked in the live world for every sample. */
    private boolean rejoinPath(ServerLevel level, Encounter e, Map<UUID, Pillager> team, CoverField field,
                               Pillager p, OpenReloadRejoinPolicy.XZ goal, long now) {
        if (!p.isAlive() || !p.onGround() || Math.abs(p.getY() - p.getBlockY()) > .01 || p.isPassenger()
                || p.isInWater() || p.isOnFire() || !p.getNavigation().isDone() || goal == null) return false;
        var from = new OpenReloadRejoinPolicy.XZ(p.getX(), p.getZ());
        double dx = goal.x() - from.x(), dz = goal.z() - from.z(), len = Math.hypot(dx, dz);
        if (!Double.isFinite(len) || len > OpenReloadRejoinPolicy.MAX_TRAVEL) return false;
        var corridor = p.getBoundingBox().expandTowards(dx, 0, dz).inflate(12);
        if (!level.getEntitiesOfClass(PrimedTnt.class, corridor, t -> HazardSensor.liveCharge(t.isAlive(), t.getFuse())).isEmpty()
                || !level.getEntitiesOfClass(MinecartTNT.class, corridor, t -> t.isPrimed() && t.isAlive()).isEmpty()) return false;
        int steps = Math.max(1, (int) Math.ceil(len * 4));
        double pad = p.getBbWidth() / 2 + .125;
        var checked = new HashSet<Foot>();
        var captain = team.get(e.captain);
        for (int i = 0; i <= steps; i++) {
            double x = from.x() + dx * i / steps, z = from.z() + dz * i / steps;
            // Threat distance is continuous; only block-level work may be deduplicated by Foot.
            for (var threat : e.cover.threats)
                if (FocusPolicy.immediateThreat(Math.hypot(x - threat.x(), z - threat.z()))) return false;
            for (int cx = (int) Math.floor(x - pad); cx <= Math.floor(x + pad); cx++)
                for (int cz = (int) Math.floor(z - pad); cz <= Math.floor(z + pad); cz++) {
                    var f = new Foot(cx, p.getBlockY(), cz);
                    if (!checked.add(f)) continue;
                    var pos = CoverField.center(f);
                    if (!field.walkable(f) || !HazardSensor.cool(level, BlockPos.containing(pos))
                            || !SquadManager.get(level).occupancy.free(e.id, p.getUUID(), null, f, now)
                            || !level.noCollision(p, p.getBoundingBox().move(pos.subtract(p.position())))) return false;
                    for (var ally : team.values()) if (ally != p && (p == captain || ally == captain)) {
                        double d = pos.distanceTo(ally.position()) + .71;
                        if (!SquadCoordinationPolicy.inCommandRange(true, d * d)) return false;
                    }
                }
        }
        return true;
    }

    /** Two consecutive samples, one promotion per original lease. Never add a mobile order. */
    static final class HoldReview {
        private Set<String> previous = Set.of();
        private Set<String> previousArea = Set.of();
        private long checked = -1;
        private boolean spent;

        void reset() { previous = previousArea = Set.of(); checked = -1; spent = false; }

        boolean due(TeamPhasePlan p, long now) {
            long age = now - p.issuedAt();
            return !spent && p.phase() == HOLD_FIRE && age > 0 && age < p.leaseTicks() && age % 3 == 0
                    && now > checked && p.assignments().values().stream().noneMatch(a -> a.duty() == RELOAD);
        }

        TeamPhasePlan check(TeamPhasePlan p, long now, Set<String> direct) {
            return check(p, now, direct, Set.of());
        }

        /** Spend the same single reissue as a promotion; never extend the original deadline. */
        TeamPhasePlan rotate(TeamPhasePlan p, long now, String low, int rounds, int capacity,
                             boolean canReloadUnderCover, boolean otherConfirmed) {
            var old = p.assignments().get(low);
            if (!due(p, now) || old == null || !old.activeFire() || !otherConfirmed
                    || rounds <= 0 || 3L * rounds >= capacity
                    || p.assignments().values().stream().filter(Assignment::activeFire).count() <= p.minimumFire()) return p;
            var table = new TreeMap<>(p.assignments());
            table.put(low, new Assignment(canReloadUnderCover ? RELOAD : OVERWATCH, STATIONARY,
                    Optional.empty(), old.sector(), 0));
            spent = true;
            return new TeamPhasePlan(HOLD_FIRE, now, p.leaseTicks() - (int) (now - p.issuedAt()), p.minimumFire(), table);
        }

        TeamPhasePlan check(TeamPhasePlan p, long now, Set<String> direct, Set<String> area) {
            if (!due(p, now)) return p;
            var table = new TreeMap<>(p.assignments());
            boolean changed = false;
            if (checked >= p.issuedAt() && now - checked == 3) for (String id : direct) {
                var old = table.get(id);
                if (!previous.contains(id) || old == null || old.duty() != SUPPRESS && old.duty() != OVERWATCH) continue;
                table.put(id, new Assignment(AIMED_FIRE, STATIONARY, Optional.empty(), old.sector(), 1));
                changed = true;
            }
            if (checked >= p.issuedAt() && now - checked == 3) for (String id : area) {
                var old = table.get(id);
                if (!previousArea.contains(id) || old == null || old.duty() != OVERWATCH) continue;
                table.put(id, new Assignment(SUPPRESS, STATIONARY, Optional.empty(), old.sector(), 6));
                changed = true;
            }
            previous = Set.copyOf(direct);
            previousArea = Set.copyOf(area);
            checked = now;
            if (!changed) return p;
            spent = true;
            return new TeamPhasePlan(HOLD_FIRE, now, p.leaseTicks() - (int) (now - p.issuedAt()), p.minimumFire(), table);
        }
    }

    private void reviewHold(ServerLevel level, Encounter e, Map<UUID, Pillager> team, TerrainMap map,
                            Point seen, long now) {
        if (extra != null || plan.assignments().values().stream().anyMatch(a -> a.duty() == RELOAD)
                || team.keySet().stream().anyMatch(id -> e.members.get(id).reloadStarted >= 0)) return;
        if (review.due(plan, now)) {
            var eligible = new LinkedHashSet<String>();
            var area = new LinkedHashSet<String>();
            var prior = plan;
            boolean spare = plan.assignments().values().stream().filter(Assignment::activeFire).count() > plan.minimumFire();
            for (var id : team.keySet()) {
                var a = order(id);
                if (a.duty() != SUPPRESS && a.duty() != OVERWATCH && !(spare && a.duty() == AIMED_FIRE)) continue;
                var m = e.members.get(id);
                var p = team.get(id);
                var g = TaczGunAdapter.snapshot(p).orElse(null);
                if (spare && a.activeFire() && operable(m, g) && 3L * g.loadedRounds() < g.capacity()
                        && covered(level, e, null, now, id, FloorUse.RETAINED)) {
                    boolean reload = g.magazine() < g.capacity() && protectedHere(new CoverField(level, map), p, e.cover.threats);
                    plan = review.rotate(prior, now, id.toString(), g.loadedRounds(), g.capacity(), reload, true);
                    if (plan != prior) {
                        TacticalTrace.log(level, e, m, "TEAM_RELIEF_ROTATE", "prior", prior.issuedAt(), "plan", now,
                                "rounds", g.loadedRounds(), "capacity", g.capacity(), "duty", order(id).duty());
                        break;
                    }
                }
                if (a.duty() == AIMED_FIRE) continue;
                var lanes = new Lanes();
                boolean reserve = understudy.order() != null && understudy.order().guns().containsKey(id);
                String reason;
                if (!operable(m, g) || !fit(p) || g.loadedRounds() <= 0 || m.role.needsWarningShot() && !m.warned)
                    reason = "GUN_OR_HEALTH";
                else if (!still(m, p) || now < m.relocateUntil || reserve && !raised(m, g)) reason = "POSE_OR_RELOCATE";
                else if (!floorReady(a.duty() == OVERWATCH || settledAim(e, m, g, now), true,
                        g.canFire() && g.shootCooldownMs() <= 0 && now >= m.nextShot, plan.issuedAt(), shots.get(id), now))
                    reason = "NOT_SETTLED_OR_COOLING";
                else if (direct(level, e, m, p, lanes::direct)) {
                    eligible.add(id.toString());
                    reason = "DIRECT";
                } else if (a.duty() == OVERWATCH && g.loadedRounds() >= 6 && pressure(level, e, m, p, now, lanes::area) != null) {
                    area.add(id.toString());
                    reason = "AREA";
                } else reason = "NO_QUALIFYING_LANE";
                if (TacticalTrace.enabled() && (reserve || (now - plan.issuedAt()) % 12 == 3 || eligible.contains(id.toString())
                        || area.contains(id.toString()))) TacticalTrace.log(level, e, m, "TEAM_HOLD_REVIEW", "plan", plan.issuedAt(),
                        "reason", reason, "center", lanes.center, "upper", lanes.upper, "area", lanes.area, "understudy", reserve);
            }
            if (plan == prior) plan = review.check(prior, now, eligible, area);
            if (plan != prior) {
                finishUnderstudy(level, e, now, "hold_reissue");
                shots.clear(); // No receipt may cross the new command boundary. Keep personal burst budgets.
                coverShots.clear();
                shotHands.clear();
                TacticalTrace.log(level, e, e.members.get(issuer), "TEAM_HOLD_REISSUE", "prior", prior.issuedAt(),
                        "plan", now, "until", now + plan.leaseTicks(), "minimumFire", plan.minimumFire());
                for (var id : team.keySet()) TacticalTrace.log(level, e, e.members.get(id), "TEAM_ASSIGN",
                        "plan", now, "duty", order(id).duty(), "sector", order(id).sector(), "sortie", false);
                return;
            }
        }
        if (understudy.order() != null || !ExposureOfferPolicy.due(plan, now)) return;
        boolean supported = covered(level, e, null, now, null, FloorUse.SORTIE);
        if (TacticalTrace.enabled()) TacticalTrace.log(level, e, e.members.get(issuer), "TEAM_EXPOSURE_REVIEW",
                "plan", plan.issuedAt(), "age", now - plan.issuedAt(), "minimumFire", plan.minimumFire(),
                "supported", supported, "supportAudit", supported ? "SUPPORTED" : floorAudit(level, e, now));
        if (!supported) return;
        var field = new CoverField(level, map);
        var offerOrder = new ArrayList<>(team.keySet());
        if (reliefArrival != null && offerOrder.remove(reliefArrival)) offerOrder.addFirst(reliefArrival);
        for (var id : offerOrder) {
            if (order(id).duty() != OVERWATCH) continue;
            var m = e.members.get(id);
            var p = team.get(id);
            var gun = sample(level, e, m, p, now, TaczGunAdapter.snapshot(p).orElse(null));
            if (!gun.live() || gun.rounds() < 6 || direct(level, e, m, p)) continue;
            var contact = new Contact(focus.toString(), distance(p.position(), seen), false, false,
                    false, now < m.hurtUntil, m.nearMissStress);
            var member = new Member(id.toString(), m.role, Math.clamp(SquadTactics.health(p), .0001, 1), gun,
                    contact, protectedHere(field, p, e.cover.threats), m.lastAdvanceAt, Map.of());
            if (!TeamExposureDirector.eligible(plan, member)) {
                if (TacticalTrace.enabled()) TeamExposureDirector.traceSkipped(level, e, plan, member);
                continue;
            }
            if (offer(level, e, team, map, field, id, now)) {
                TacticalTrace.log(level, e, m, "TEAM_ASSIGN", "plan", plan.issuedAt(), "duty", order(id).duty(),
                        "sector", order(id).sector(), "sortie", true, "reviewAt", now);
                return;
            }
        }
    }

    private String invalid(ServerLevel level, Encounter e, Map<UUID, Pillager> team, long now) {
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            var a = order(m.id);
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (!Objects.equals(weapons.get(m.id), g == null ? null : g.gunId().toString())) return "weapon_changed";
            if (m.id.equals(extra) || openReloading(m.id) || rejoining(m.id)) continue; // Personal leases have their own validation.
            if (a.duty() == RELOAD && (g == null || !g.reloading() && (m.reloadStarted >= plan.issuedAt()
                    || 3L * g.loadedRounds() >= g.capacity()))) return "reload_finished_or_lost";
            if (a.duty() == OVERWATCH && m.reloadStarted >= 0 && g != null && !g.reloading()) return "reload_finished";
            if (a.activeFire() || a.duty() == MOVE) {
                if (!operable(m, g) || g.loadedRounds() < 1 || !fit(p)) return "gun_or_health";
                if (a.duty() == SUPPRESS && g.loadedRounds() < a.minimumRounds()) return "suppression_reserve";
                if (a.duty() == MOVE) {
                    var c = reserved.get(m.id);
                    if (PeekController.arrived(p.position(), c.hide())) {
                        var field = new CoverField(level, SquadManager.get(level).arena.terrain());
                        if (!protectedHere(field, p, e.cover.threats)) return "hide_exposed";
                        var destination = a.destination().orElseThrow();
                        var progress = moving.get(m.id);
                        if (progress != null && c.hide().equals(foot(p))
                                && SquadManager.get(level).occupancy.owns(e.id, m.id, c.hide(), false, now)) {
                            int transferred = recoveryMove.transferLanding(m.id, progress.departure(), destination, foot(p));
                            if (transferred > 0) TacticalTrace.log(level, e, m, "TEAM_RECOVERY_LANDING_TRANSFER",
                                    "plan", plan.issuedAt(), "from", progress.departure(), "feet", c.hide(), "receipts", transferred);
                        }
                        if (destination.reliefWindow()) {
                            reliefArrival = m.id;
                            reliefFocus = focus;
                            reliefUntil = now + 8;
                            TacticalTrace.log(level, e, m, "TEAM_RELIEF_ARRIVED", "plan", plan.issuedAt(), "feet", c.hide());
                        }
                        return "arrived";
                    }
                    if (SquadTactics.health(p) <= MovementThreatPolicy.LOW_HEALTH || !SquadManager.get(level).occupancy
                            .owns(e.id, m.id, c.hide(), false, now) || !CoverCoordinator.reserve(level, e, m, c.id(), c.hide(), now))
                        return "movement_invalid";
                } else if (a.duty() == SUPPRESS ? pressure(level, e, m, p, now) == null
                        : !direct(level, e, m, p) && continuation(level, e, m, p, now) == null)
                    return "lane_lost";
            }
        }
        return null;
    }

    private static boolean still(Encounter.Member m, Pillager p) {
        return !p.isSprinting() && m.movement.canShoot()
                && PeekController.settled(p.getNavigation().isDone(), p.getDeltaMovement());
    }

    private static boolean raised(Encounter.Member m, TaczGunAdapter.State g) {
        return g != null && m.aiming && g.aiming() && !m.prone && !g.prone();
    }

    /** The stance setter deduplicates requests. Reconcile a lost native pose before requesting it again. */
    private static void raise(Encounter.Member m, Pillager p, TaczGunAdapter.State g) {
        if (!raised(m, g)) {
            m.aimSince = -1;
            m.aiming = g.aiming();
            m.prone = g.prone();
        }
        GunnerBrain.stance(m, p, true, false);
    }

    private static boolean settledAim(Encounter e, Encounter.Member m, TaczGunAdapter.State g, long now) {
        return raised(m, g) && m.aimSince >= 0 && m.local != null
                && now - m.aimSince >= FireControl.delay(e, m, TacticAdvisor.advise(m.local.primary(now)), false);
    }

    static boolean floorReady(boolean posed, boolean lane, boolean canFire, long issuedAt, Long receipt, long now) {
        return posed && lane && now >= issuedAt && (canFire || receipt != null && receipt >= issuedAt
                && receipt <= now && now - receipt <= SHOT_TTL);
    }

    private enum FloorUse {
        LIVE(0), RETAINED(8), SORTIE(ExposureOfferPolicy.REQUIRED_TICKS);
        final int budgetTicks;
        FloorUse(int budgetTicks) { this.budgetTicks = budgetTicks; }
    }

    /** Recheck live shooters at the point of consumption, not just at issue. Cooling guns need shot evidence. */
    private boolean covered(ServerLevel level, Encounter e, Assignment mover, long now) {
        return covered(level, e, mover, now, null, FloorUse.LIVE);
    }

    /** Read-only explanation for a transient loss of the formal fire floor during an accepted sortie. */
    private String floorAudit(ServerLevel level, Encounter e, long now) {
        if (plan == null) return "NO_PLAN";
        if (preparation.order() != null) return "PREPARING";
        if (!focus.equals(e.target)) return "FOCUS_CHANGED";
        if (!issuer.equals(e.captain)) return "ISSUER_CHANGED";
        if (now < plan.issuedAt()) return "BEFORE_ISSUE";
        if (now - plan.issuedAt() >= plan.leaseTicks()) return "LEASE_EXPIRED";
        var out = new ArrayList<String>();
        for (var m : e.members.values()) {
            var a = order(m.id);
            if (a == null || !a.activeFire() || m.id.equals(extra) || openReloading(m.id) || rejoining(m.id)
                    || evading.contains(m.id)) continue;
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null) { out.add(m.id + ":UNLOADED"); continue; }
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (g == null || !operable(m, g)) { out.add(m.id + ":GUN_UNAVAILABLE"); continue; }
            var why = new ArrayList<String>();
            if (!fit(p)) why.add("UNFIT");
            if (!still(m, p)) why.add("NOT_STILL");
            if (now < m.relocateUntil) why.add("RELOCATING");
            if (p.getDeltaMovement().horizontalDistanceSqr() >= .003) why.add("JITTER");
            if (g.loadedRounds() <= 0) why.add("EMPTY");
            if (!g.gunId().toString().equals(weapons.get(m.id))) why.add("WEAPON_CHANGED");
            if (m.role.needsWarningShot() && !m.warned) why.add("NEEDS_WARNING");
            if (g.loadedRounds() < a.minimumRounds())
                why.add("LOW_AMMO=" + g.loadedRounds() + "/" + a.minimumRounds());
            boolean lane = a.duty() == SUPPRESS ? pressure(level, e, m, p, now) != null : direct(level, e, m, p);
            if (!lane) why.add(a.duty() == SUPPRESS ? "NO_AREA" : "NO_DIRECT");
            boolean posed = a.duty() == SUPPRESS
                    ? raised(m, g) && m.aimSince >= 0 && m.aimSince <= now : settledAim(e, m, g, now);
            if (!posed) why.add(a.duty() == SUPPRESS ? "NOT_RAISED" : "NOT_SETTLED");
            boolean canFire = g.canFire() && g.shootCooldownMs() <= 0 && now >= m.nextShot;
            if (!canFire) why.add("NOT_READY");
            Long receipt = shots.get(m.id);
            if (!floorReady(posed, lane, canFire, plan.issuedAt(), receipt, now)) {
                if (receipt == null || receipt < plan.issuedAt()) why.add("NO_RECEIPT");
                else why.add("RECEIPT_AGE=" + (now - receipt));
            }
            out.add(m.id + ":" + (why.isEmpty() ? "CANDIDATE_OK" : String.join("+", why)));
        }
        return "need=" + plan.minimumFire() + ",shooters="
                + (out.isEmpty() ? "NONE" : String.join(";", out));
    }

    private boolean covered(ServerLevel level, Encounter e, Assignment mover, long now, UUID omit, FloorUse use) {
        if (plan == null || preparation.order() != null || !focus.equals(e.target) || !issuer.equals(e.captain)
                || now < plan.issuedAt() || now - plan.issuedAt() >= plan.leaseTicks()) return false;
        int budgetTicks = use.budgetTicks;
        int count = 0;
        for (var m : e.members.values()) {
            var a = order(m.id);
            if (a == null || !a.activeFire() || m.id.equals(extra) || openReloading(m.id) || rejoining(m.id)
                    || m.id.equals(omit) || evading.contains(m.id)) continue;
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null || !fit(p) || !still(m, p) || now < m.relocateUntil
                    || p.getDeltaMovement().horizontalDistanceSqr() >= .003) continue;
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (!operable(m, g) || g.loadedRounds() <= 0 || !g.gunId().toString().equals(weapons.get(m.id))
                    || m.role.needsWarningShot() && !m.warned) continue;
            // HOLD suppression is paced at >= 4 ticks. AIMED and moving support use the faster 2-tick bound.
            int budget = a.duty() == SUPPRESS && plan.phase() == HOLD_FIRE ? (budgetTicks + 1) / 2 : budgetTicks;
            if (g.loadedRounds() < a.minimumRounds() || budget > 0
                    && g.loadedRounds() < TeamPhasePlanner.supportBudget(g.capacity(), budget)) continue;
            boolean lane = a.duty() == SUPPRESS ? pressure(level, e, m, p, now) != null : direct(level, e, m, p);
            Long shot = shots.get(m.id);
            if (omit != null && !floorReady(true, lane, false, plan.issuedAt(), shot, now)) continue;
            if (mover != null) {
                if (supports(a, mover, plan.issuedAt(), shot, now, lane && raised(m, g))) return true;
            } else {
                boolean live = floorReady(a.duty() == SUPPRESS ? raised(m, g) && m.aimSince >= 0 && m.aimSince <= now
                        : settledAim(e, m, g, now), lane, g.canFire() && g.shootCooldownMs() <= 0 && now >= m.nextShot,
                        plan.issuedAt(), shot, now);
                if (use == FloorUse.SORTIE) live = ExposureOfferPolicy.supports(live, plan.issuedAt(), shot, now);
                if (live && ++count >= plan.minimumFire()) return true;
            }
        }
        return false;
    }

    static boolean conflicts(TeamPhasePlan.Duty duty, boolean walkingSuppression) {
        if (duty == null) return false;
        return switch (duty) {
            case MOVE -> !walkingSuppression; // only the existing authorised walking suppression path
            case RELOAD, FLANK, EVACUATE, DECOY -> true;
            case AIMED_FIRE, SUPPRESS, CLOSE_FIRE, OVERWATCH -> false;
        };
    }

    boolean blocksTrigger(UUID id, boolean walkingSuppression) {
        var a = order(id);
        return conflicts(a == null ? null : a.duty(), walkingSuppression && a != null && a.profile() == ASSAULT_WALK)
                || evading.contains(id) || exposing(id) || openReloading(id) || rejoining(id) || id.equals(extra)
                || recoveryMove.active() != null && recoveryMove.active().mover().equals(id);
    }

    boolean occupied(UUID id) {
        return blocksTrigger(id, false) || station.owns(id) || longGuns.active(id);
    }

    boolean busyForReload(UUID id) {
        var a = order(id);
        return (a == null || a.duty() != RELOAD) && occupied(id);
    }

    boolean needsFire(UUID id) {
        var a = order(id);
        return a != null && a.activeFire() || preparation.order() != null && preparation.order().guns().containsKey(id)
                || understudy.order() != null && understudy.order().guns().containsKey(id);
    }

    // Stepping away is optional. A deployment already using the movement budget means reload here.
    boolean spareReloadStep(Encounter e, long now) {
        return !emergency && recoveryMove.active() == null && rejoin == null && exposure == null
                && (open == null || open.active() == null) && !station.deploying(now)
                && (plan == null || plan.assignments().values().stream().noneMatch(a -> a.duty() == MOVE))
                && e.members.values().stream().noneMatch(m -> m.role != Role.SNIPER && (m.fieldReload.moving() || longGuns.active(m.id)));
    }

    static void lower(Encounter.Member m, Pillager p) {
        GunnerBrain.stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
    }

    private void move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Assignment a, long now) {
        var c = reserved.get(m.id);
        var progress = moving.get(m.id);
        if (!covered(level, e, a, now)) {
            GunnerBrain.stop(m, p);
            lower(m, p);
            if (progress != null || now - plan.issuedAt() >= START_WAIT) end(level, e, "support_lost");
            return;
        }
        if (e.shortRange.forwardHold(level, e, m, p, now, true)) return;
        var eye = e.cover.observed(e.target, now, FRESH);
        var manager = SquadManager.get(level);
        var field = new CoverField(level, manager.arena.terrain());
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (eye == null || !operable(m, g) || g.loadedRounds() < (progress == null ? a.minimumRounds() : 1)
                || !manager.occupancy.owns(e.id, m.id, c.hide(), false, now)
                || !safeForward(distance(p.position(), eye), CoverCoordinator.range(c.hide(), eye), progress != null)) {
            end(level, e, "leg_invalid"); return;
        }
        double d = p.position().distanceTo(CoverField.center(c.hide()));
        if (progress != null && now - progress.tick() > 12) { end(level, e, "no_progress"); return; }
        if (progress != null && foot(p).equals(c.hide())) {
            if (!safe(field, c.hide(), e.cover.threats)) { end(level, e, "hide_lost"); return; }
            var center = CoverField.center(c.hide());
            p.getMoveControl().setWantedPosition(center.x, center.y, center.z, Math.min(1, d * 1.5));
            if (a.profile() == ASSAULT_WALK) shoot(level, e, m, p, now, true, true);
            else lower(m, p);
            return;
        }
        var leg = leg(level, e, p, field, c, eye, now);
        if (leg == null) { end(level, e, "path_blocked"); return; }
        boolean walk = a.profile() == ASSAULT_WALK;
        if (walk && pressure(level, e, m, p, now) == null) { end(level, e, "walk_lane_lost"); return; }
        var mode = walk ? MovementState.WALK : MovementState.RUN;
        if (p.getNavigation().getPath() != leg.path() && !p.getNavigation().moveTo(leg.path(), mode.speedMultiplier())) {
            end(level, e, "navigation_failed"); return;
        }
        if (progress == null) {
            m.lastAdvanceAt = now;
            TacticalTrace.log(level, e, m, "TEAM_MOVE_START", "plan", plan.issuedAt(), "profile", a.profile(), "feet", c.hide());
        }
        if (progress == null || d < progress.remaining() - .1)
            moving.put(m.id, new Progress(d, now, progress == null ? foot(p) : progress.departure()));
        GunnerBrain.movement(m, p, mode);
        if (walk) shoot(level, e, m, p, now, true, true);
        else lower(m, p);
    }

    private Vec3 continuation(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var burst = aimedBursts.get(m.id);
        if (plan == null || plan.phase() != HOLD_FIRE || burst == null || !burst.canContinue(e.target, now)
                || now < m.hurtUntil || pinned(m, now) || now < m.relocateUntil
                || Perception.visible(level, e, p, CombatTarget.resolve(level, e), FireControl.range(m.role, e.environment)))
            return null; // A friendly crossing a visible lane isn't a license to suppress.
        var point = burst.lastVisible.point();
        return p.getEyePosition().distanceTo(point) <= FireControl.range(m.role, e.environment)
                && FireControl.lane(level, e, p, point) ? point : null;
    }

    void recordShot(ServerLevel level, Encounter e, Encounter.Member m, long now, FireControl.Outcome result,
                    String intent, boolean fixed) {
        var a = order(m.id);
        if (a == null || !fired(result)) return;
        if (fixed && !m.id.equals(extra) && !openReloading(m.id) && !rejoining(m.id)) {
            shots.put(m.id, now);
            if (open != null && plan.phase() == HOLD_FIRE && a.activeFire()) {
                var shooter = SquadManager.loaded(level, e, m.id);
                boolean successor = SUCCESSOR && e.arena && rejoin != null && rejoin.successor != null
                        && plan.issuedAt() > rejoin.successor.expired();
                var receipt = WALK && shooter != null
                        ? RejoinCover.observe(successor, plan.issuedAt(), now, a.duty(), intent, result) : null;
                if (receipt != null) coverShots.put(m.id, receipt);
                else coverShots.remove(m.id);
                if (shooter != null) shotHands.put(m.id, shooter.getMainHandItem());
                else shotHands.remove(m.id);
                var lease = open.active();
                if (openShots.record(lease, m.id, now, a, result, intent))
                    TacticalTrace.log(level, e, m, "OPEN_RELOAD_SHOT", "command", lease.commandId(),
                            "request", lease.requestId(), "requester", lease.requester(), "plan", plan.issuedAt(),
                            "shooter", m.id, "intent", intent, "result", result);
            }
        }
        TacticalTrace.log(level, e, m, "TEAM_SHOT", "plan", plan.issuedAt(), "duty", a.duty(), "result", result,
                "intent", intent, "sortie", m.id.equals(extra));
    }

    private UUID advancingAlly(ServerLevel level, Encounter e, UUID shooter, Vec3 point, long now) {
        for (var ally : e.members.values()) {
            if (ally.id.equals(shooter) || ally.wounded.active() || evading.contains(ally.id)
                    || openReloading(ally.id) || rejoining(ally.id) || ally.reloadStarted >= 0) continue;
            var actor = SquadManager.loaded(level, e, ally.id);
            if (actor == null || !actor.isAlive() || actor.isNoAi() || !fit(actor)) continue;
            // Includes short-gun terrain runs (not always vanilla navigation), line formation,
            // no-plan transfers and support station legs. The order alone is never sufficient.
            var step = FireControl.stride(ally, actor);
            boolean owned = station.owns(ally.id) || longGuns.active(ally.id) || e.shortRange.forwardAssigned(ally, now)
                    || order(ally.id) != null && order(ally.id).duty() == MOVE;
            if (owned && !step.navigating() && step.gait() == MovementState.RUN)
                step = new CoveringFire.Stride(step.gait(), step.sprint(), ally.runGaitActive, step.from(), step.feet());
            if (CoveringFire.transferring(step, point, owned)) return ally.id;
        }
        return null;
    }

    // Both halves of the pair use the same exclusions. Only the current move owner can opt in
    // to the walking branch; neither a WALK pose nor an arena-wide permit is an order to fire.
    private CoveringFire.Gun supportGun(Encounter e, Encounter.Member m, Pillager p, TaczGunAdapter.State g,
                                        long now, boolean walking) {
        return supportGun(e, m, p, g, now, walking, false);
    }

    // Only a route's backing check can inspect a stationary partner across a scan/plan gap.
    private CoveringFire.Gun supportGun(Encounter e, Encounter.Member m, Pillager p, TaczGunAdapter.State g,
                                        long now, boolean walking, boolean transit) {
        if (!managed || emergency || plan != null && (walking || transit || !currentPlan(e) || order(m.id) != null)
                || !e.arena || e.playerMode() || e.rival == null || !transit && e.target == null
                || e.withdrawing() || e.paused() || e.waiting() || e.reactingToFirstContact(now) || now < e.threatUntil
                || !operable(m, g) || m.role != Role.MACHINE_GUNNER && m.role != Role.RIFLEMAN
                || !p.isAlive() || p.isNoAi() || m.local == null || m.prone || g.prone() || m.missingSince >= 0
                || g.gunId() == null || !g.gunId().toString().equals(m.weapon)) return null;
        boolean free = order(m.id) == null && (!station.owns(m.id) || walking && station.covering(m.id)) && (!longGuns.active(m.id)
                || walking && longGuns.anchor(m.id) != null) && m.peek == null
                && !evading.contains(m.id) && !exposing(m.id) && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id)
                && extra == null && rejoin == null && exposure == null && (open == null || open.active() == null)
                && preparation.order() == null && understudy.order() == null && recoveryMove.active() == null
                && (transit || prepareAborted != now && recoveryEnded != now) && !busyRecovery(m, now)
                && !m.defence.checkingSide(now) && m.defence.aimSince < 0;
        return new CoveringFire.Gun(m.id, m.role, Perception.classify(g.gunId().toString()),
                g.loadedRounds(), g.capacity(), free, still(m, p) && !m.terrain.walkingStep(), fit(p) && !m.wounded.active() && !pinned(m, now)
                && now >= m.hurtUntil, ready(m, p, g, now), m.reloadStarted >= 0 || g.reloading());
    }

    private UUID stationaryAlly(ServerLevel level, Encounter e, Encounter.Member mover, Vec3 point, long now) {
        return stationaryAlly(level, e, mover, point, now, false);
    }

    private UUID stationaryAlly(ServerLevel level, Encounter e, Encounter.Member mover, Vec3 point, long now,
                                boolean maintaining) {
        var reserved = longGuns.anchor(mover.id);
        for (var ally : e.members.values()) {
            if (ally.id.equals(mover.id) || reserved != null && !reserved.equals(ally.id)
                    || ally.role != Role.RIFLEMAN && ally.role != Role.MACHINE_GUNNER) continue;
            var p = SquadManager.loaded(level, e, ally.id);
            if (p == null || !still(ally, p)) continue;
            var state = TaczGunAdapter.snapshot(p).orElse(null);
            var gun = supportGun(e, ally, p, state, now, false, maintaining);
            // A physical covering shot puts the anchor on cooldown. It remains in place,
            // but that exception is never passed to either walking or stationary fire.
            if (gun == null || !gun.eligible() && !(maintaining && gun.free() && gun.fit() && gun.stationary()
                    && !gun.reloading() && OverwatchOpportunity.usable(gun.role(), gun.category(), gun.loaded(), gun.capacity())
                    && (state.shootCooldownMs() > 0 || now < ally.nextShot))) continue;
            int range = FireControl.range(ally.role, e.environment);
            double distance = p.getEyePosition().distanceTo(point);
            if ((distance <= range || CoveringFire.envelope(ally.role, range, distance))
                    && !ally.terrain.front.exposed(level, e, ally, p, now)
                    && HazardSensor.cool(level, p.blockPosition()) && FireControl.lane(level, e, p, point)) return ally.id;
        }
        return null;
    }

    private UUID pairForWalk(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                             TaczGunAdapter.State g, int range, long now) {
        if (longGuns.active(m.id)) return longGuns.anchor(m.id);
        var gun = supportGun(e, m, p, g, now, true);
        if (gun == null || !gun.usable()) return null;
        var visual = transferVisual(e, now);
        if (visual == null) return null;
        var point = visual.point();
        return CoveringFire.envelope(m.role, range, p.getEyePosition().distanceTo(point))
                && FireControl.lane(level, e, p, point) ? stationaryAlly(level, e, m, point, now) : null;
    }

    private CoveringFire.Report transferVisual(Encounter e, long now) {
        var seen = e.cover.observed(e.target, now, CoveringFire.FRESH);
        var team = seen == null ? null : new CoveringFire.Report(e.target,
                new Vec3(seen.x(), seen.y(), seen.z()), e.cover.visualTick(e.target));
        return coveringFire.primary(e.target, team, now);
    }

    private long nextTransferScan;

    // One idle observer per four ticks. Read other actors only through the arena candidate and
    // perception gates. No opponent orders, hidden velocity, target switch or named sight credit.
    private void observeTransfers(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (now < nextTransferScan) return;
        nextTransferScan = now + 4;
        var eye = p.getEyePosition();
        var look = p.getViewVector(1);
        var range = Math.min(70, Perception.scanRange(e.arena, m.role, false));
        for (var other : CombatTarget.candidates(level, e)) {
            var id = other.getUUID();
            var seen = e.cover.observed(id, now, 6);
            long at = e.cover.visualTick(id);
            if (seen != null && at >= 0)
                coveringFire.observe(new CoveringFire.Report(id, new Vec3(seen.x(), seen.y(), seen.z()), at), now);
            if (at != now && Perception.inView(look, other.getEyePosition().subtract(eye))
                    && Perception.visible(level, e, p, other, range))
                coveringFire.observe(new CoveringFire.Report(id, other.getEyePosition(), now), now);
        }
    }

    boolean healthyBacking(ServerLevel level, Encounter e, Encounter.Member casualty, Vec3 point, long now) {
        for (var ally : e.members.values()) {
            if (ally == casualty || ally.wounded.active() || ally.role != Role.RIFLEMAN && ally.role != Role.MACHINE_GUNNER
                    || ally.reloadStarted >= 0 || now < ally.hurtUntil || pinned(ally, now) || evading.contains(ally.id)
                    || openReloading(ally.id) || rejoining(ally.id)) continue;
            var actor = SquadManager.loaded(level, e, ally.id);
            if (actor == null || !actor.isAlive() || actor.isNoAi() || !fit(actor) || !still(ally, actor)) continue;
            var gun = TaczGunAdapter.snapshot(actor).orElse(null);
            if (!operable(ally, gun) || !gun.gunId().toString().equals(ally.weapon)
                    || !ready(ally, actor, gun, now) && !coveringFire.backing(ally.id, e.target, now)
                    || !OverwatchOpportunity.usable(ally.role, Perception.classify(ally.weapon), gun.loadedRounds(), gun.capacity())) continue;
            int range = FireControl.range(ally.role, e.environment);
            double distance = actor.getEyePosition().distanceTo(point);
            if ((distance <= range || CoveringFire.envelope(ally.role, range, distance))
                    && !ally.terrain.front.exposed(level, e, ally, actor, now) && HazardSensor.cool(level, actor.blockPosition())
                    && FireControl.lane(level, e, actor, point)) return true;
        }
        return false;
    }

    private boolean coverAdvance(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                  TaczGunAdapter.State g, long now, boolean walking) {
        var gun = supportGun(e, m, p, g, now, walking);
        if (gun == null || !gun.free() || !gun.fit() || !walking && !gun.stationary()) return false;
        if (!walking) observeTransfers(level, e, m, p, now);
        if (!gun.usable() || !coveringFire.due(m.id, now)) return false;
        if (plan != null && !covered(level, e, null, now, m.id, FloorUse.LIVE)) return false;
        var visual = transferVisual(e, now);
        var primary = visual == null ? null : visual.point();
        int range = FireControl.range(m.role, e.environment);
        var offer = walking ? coveringFire.walking(gun, FireControl.stride(m, p), p.getEyePosition(), range, e.target,
                visual, now, () -> stationaryAlly(level, e, m, primary, now), ray -> FireControl.lane(level, e, p, ray))
                : coveringFire.offer(gun, p.getEyePosition(), range, e.target, visual, now,
                () -> advancingAlly(level, e, m.id, primary, now), ray -> FireControl.lane(level, e, p, ray), true);
        if (offer == null && !walking) offer = coveringFire.counter(gun, p.getEyePosition(), range, e.target, now,
                ray -> FireControl.lane(level, e, p, ray));
        if (offer == null || !HazardSensor.cool(level, p.blockPosition())) return false;
        var report = offer.report();
        var point = report.point();
        raise(m, p, g);
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
        m.aimSince = -1;
        m.burst = 0;
        var actual = TaczGunAdapter.snapshot(p).orElse(null);
        if (!raised(m, actual) || !walking && !still(m, p) || !ready(m, p, actual, now) || !g.gunId().equals(actual.gunId())
                || g.loadedRounds() != actual.loadedRounds()) return true;
        m.aimSince = now;
        var result = FireControl.fireCovering(level, e, m, p, now, offer);
        // An area shot must not pre-charge the next named aim or consume its burst allowance.
        m.aimSince = -1;
        m.burst = 0;
        if (coveringFire.record(offer, result)) TacticalTrace.log(level, e, m, offer.source(),
                "focus", TacticalTrace.code(report.focus()), "mover", TacticalTrace.code(offer.mover()),
                "anchor", TacticalTrace.code(walking ? offer.anchor() : m.id),
                "reportAge", now - report.seenAt(), "directRange", offer.directRange(), "intent", offer.intent(),
                "result", result, "roundsBefore", g.loadedRounds(), "aimPoint", point,
                "observedFrom", offer.origin() == null ? null : offer.origin().point(),
                "observedDt", offer.origin() == null ? null : report.seenAt() - offer.origin().seenAt());
        return true;
    }

    private void shoot(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                       boolean suppress, boolean walking) {
        if (!walking && !emergency && m.terrain.front.exposed(level, e, m, p, now)) {
            lower(m, p);
            return;
        }
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!operable(m, g) || g.loadedRounds() == 0) {
            lower(m, p);
            FireControl.service(level, e, m, p, now, false);
            return;
        }
        Vec3 point = suppress ? pressure(level, e, m, p, now)
                : FireControl.clearShot(level, e, m, p, now) ? m.sight : null;
        if (plan != null && !focus.equals(e.target)) { end(level, e, "focus_changed"); lower(m, p); return; }
        boolean aimedHold = !suppress && plan != null && plan.phase() == HOLD_FIRE && aimed(m.id);
        boolean continuing = aimedHold && point == null;
        if (continuing) point = continuation(level, e, m, p, now);
        else if (aimedHold) aimedBursts.computeIfAbsent(m.id, ignored -> new TeamExposureDirector.Burst())
                .seen(new TeamExposureDirector.Observation(e.target, point, now));
        if (point == null) {
            if (!suppress && !walking && !aimedHold && coverAdvance(level, e, m, p, g, now, false)) return;
            lower(m, p);
            return;
        }
        if (!walking && plan != null && !still(m, p)) m.aimSince = -1;
        if (plan != null) raise(m, p, g);
        else GunnerBrain.stance(m, p, true, false);
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
        if (!raised(m, TaczGunAdapter.snapshot(p).orElse(null)) || !walking && plan != null && !still(m, p)) {
            m.aimSince = -1;
            return;
        }
        if (m.aimSince < 0) m.aimSince = now;
        if (!g.canFire() || g.shootCooldownMs() > 0 || now < m.nextShot || plan != null && now < m.relocateUntil) return;
        var result = suppress || continuing ? FireControl.fireSuppression(level, e, m, p, now, OrderType.SUPPRESS, point, walking)
                : FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD,
                        false, Integer.MAX_VALUE);
        var intent = continuing ? TeamExposureDirector.Intent.SUPPRESSIVE_CONTINUE
                : suppress ? TeamExposureDirector.Intent.SUPPRESSIVE_BURST : TeamExposureDirector.Intent.AIMED_FIRE;
        if (aimedHold) aimedBursts.get(m.id).record(intent, result, now);
        if (suppress && !walking && plan != null && plan.phase() == HOLD_FIRE && fired(result))
            m.nextShot = Math.max(m.nextShot, now + (3L * g.loadedRounds() <= g.capacity() ? 6 : 4));
        recordShot(level, e, m, now, result, intent.name(), !walking && !continuing);
    }

    private void prepare(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (m.peek != null) m.peek.cancel(level, e, m, p, now, "team_prepare", false);
        GunnerBrain.stop(m, p);
        var pending = preparation.order() != null ? preparation.order() : understudy.order();
        if (pending == null || !pending.guns().containsKey(m.id)) { lower(m, p); return; }
        var captain = SquadManager.loaded(level, e, pending.issuer());
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!pending.valid(e.captain, e.target, now) || e.withdrawing() || captain == null
                || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))
                || !operable(m, g) || !pending.guns().get(m.id).equals(g.gunId().toString()) || g.loadedRounds() == 0
                || !fit(p) || pinned(m, now) || now < m.hurtUntil || now < e.threatUntil
                || pending == understudy.order() && (m.reloadStarted >= 0 || m.role.needsWarningShot() && !m.warned
                || !direct(level, e, m, p) && (g.loadedRounds() < 6 || pressure(level, e, m, p, now) == null))) {
            if (pending == understudy.order()) finishUnderstudy(level, e, now, "command_gun_or_lane_lost");
            else finishPreparation(level, e, now, "command_or_gun_interrupted", false);
            lower(m, p);
            return;
        }
        var area = pending.area();
        p.getLookControl().setLookAt(area.x(), area.y(), area.z(), 30, 25);
        raise(m, p, g);
        if (!still(m, p) || !raised(m, TaczGunAdapter.snapshot(p).orElse(null))) m.aimSince = -1;
        else if (m.aimSince < 0) m.aimSince = now;
    }

    private boolean spareWatch(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!opportunity.closeAvailable(plan, m.id, m.role, now) || emergency || !currentPlan(e) || m.id.equals(issuer)
                || extra != null || exposure != null || rejoin != null || open != null && open.active() != null
                || preparation.order() != null || recoveryMove.active() != null || prepareAborted == now || recoveryEnded == now
                || m.prone || !still(m, p) || m.local == null) return false;
        if (now < m.hurtUntil) {
            m.defence.watchBlocked(level, e, m, plan.issuedAt(), now, "RECENT_HIT");
            return false;
        }
        return true;
    }

    private enum WatchScope { BLOCKED, NORMAL, NEAR_ONLY }

    private WatchScope watchScope(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (plan == null || !managed || !spareWatch(level, e, m, p, now)) return WatchScope.BLOCKED;
        var report = e.cover.observed(e.target, now, FRESH);
        if (report != null) {
            // The usual spare still requires a current-plan receipt for each live gun.
            if (covered(level, e, null, now, m.id, FloorUse.LIVE)) return WatchScope.NORMAL;
            // Never borrow a duty. Only an already idle OVERWATCH unable to deliver either
            // direct or area fire can defend locally when even the ordinary live floor fails.
            double distance = p.getEyePosition().distanceTo(new Vec3(report.x(), report.y(), report.z()));
            int range = FireControl.range(m.role, e.environment);
            if (distance > range && NearDefence.stranded(now - plan.issuedAt(), distance, range,
                    direct(level, e, m, p), covered(level, e, null, now))) return WatchScope.NEAR_ONLY;
        }
        m.defence.watchBlocked(level, e, m, plan.issuedAt(), now, report != null ? "LIVE_FLOOR" : "NO_REPORT");
        return WatchScope.BLOCKED;
    }

    private boolean fullRangeWatch(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!opportunity.available(plan, m.id, m.role, now)) return false;
        // Use only a fresh reported point for the range test, never a hidden enemy's coordinates.
        var seen = e.cover.observed(e.target, now, FRESH);
        return seen != null && p.getEyePosition().distanceTo(new Vec3(seen.x(), seen.y(), seen.z()))
                > FireControl.range(m.role, e.environment) && covered(level, e, null, now);
    }

    /** Idle self-defence or a single spare watch gun. Neither can fulfil a plan's floor. */
    boolean mayDefend(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, PersonalThreat.Sight sight) {
        // Only the exact alternate selected on this tick gets the pressure exception. A hit,
        // another member's report, an earlier frame or an ordinary watch sight cannot grant it.
        var response = CloseThreat.response(m.defence.rear.owns(sight.target().getUUID(), e.target, now),
                now, e.threatUntil, pinned(m, now));
        if (response == CloseThreat.Response.BLOCKED) return false;
        if (response == CloseThreat.Response.PRIVATE) {
            return !sight.peripheral() && sight.tick() == now && closePost(level, e, m, p, now)
                    && closeGun(e, m, p, TaczGunAdapter.snapshot(p).orElse(null), now, false);
        }
        var scope = watchScope(level, e, m, p, now);
        return !sight.peripheral() && (scope != WatchScope.NEAR_ONLY || p.distanceToSqr(sight.target()) <= NearDefence.NEAR * NearDefence.NEAR)
                && mayDefend(e, m, p, now, scope);
    }

    private boolean mayDefend(Encounter e, Encounter.Member m, Pillager p, long now, WatchScope scope) {
        return managed && (localRecovery() && plan == null && order(m.id) == null || scope != WatchScope.BLOCKED)
                && understudy.order() == null
                && !openReloading(m.id) && !rejoining(m.id) && !exposing(m.id) && !m.id.equals(extra)
                && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id) && !longGuns.active(m.id)
                && e.arena && !e.playerMode() && e.rival != null && e.target != null
                && !e.withdrawing() && !e.waiting() && !e.paused() && !e.reactingToFirstContact(now) && now >= e.threatUntil
                && !evading.contains(m.id) && !pinned(m, now) && m.peek == null
                && p.isAlive() && !p.isNoAi() && fit(p) && m.reloadStarted < 0 && now >= m.relocateUntil
                && !m.needsDraw && m.movement.canShoot() && !p.isSprinting() && p.getNavigation().isDone()
                && (!m.role.needsWarningShot() || m.warned);
    }

    private boolean defend(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (plan != null && !m.defence.watchDue(plan.issuedAt(), now, m.slot)) return false;
        var scope = watchScope(level, e, m, p, now);
        if (!mayDefend(e, m, p, now, scope)) return false;
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!operable(m, g) || g.loadedRounds() <= 0) return false;
        boolean acquire = plan == null || ready(m, p, g, now);
        boolean fullRange = false;
        if (plan != null) {
            String gun = g.gunId().toString();
            if (!gun.equals(weapons.get(m.id)) || !OverwatchOpportunity.usable(m.role, Perception.classify(gun),
                    g.loadedRounds(), g.capacity()) || !acquire && !m.defence.tracking(plan.issuedAt(), now)) return false;
            fullRange = scope == WatchScope.NORMAL && fullRangeWatch(level, e, m, p, now) && !direct(level, e, m, p);
        }
        var sight = m.defence.select(level, e, m, p, now, plan == null ? -1 : plan.issuedAt(), fullRange, acquire,
                scope == WatchScope.NEAR_ONLY);
        if (sight == null) return false;
        return engagePersonal(level, e, m, p, now, sight, acquire, fullRange);
    }

    boolean engagePersonal(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                           PersonalThreat.Sight sight, boolean acquire, boolean fullRange) {
        boolean close = m.defence.rear.owns(sight.target().getUUID(), e.target, now);
        m.aimSince = -1;
        GunnerBrain.stop(m, p);
        GunnerBrain.stance(m, p, true, !close && m.prone);
        var point = sight.point();
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
        // A side contact only requests a turn. Start the normal aim delay on a new in-cone sight.
        if (sight.peripheral()) {
            m.defence.aimSince = -1;
            return true;
        }
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!raised(m, g) || !still(m, p)) {
            m.defence.aimSince = -1;
            return true;
        }
        if (m.defence.aimSince < 0) m.defence.aimSince = now;
        if (!close && plan != null && acquire && ready(m, p, g, now)) {
            if (m.defence.aimSince == now) TacticalTrace.log(level, e, m, "TEAM_WATCH_CONTACT",
                    "plan", plan.issuedAt(), "until", plan.issuedAt() + plan.leaseTicks(), "focus", TacticalTrace.code(focus),
                    "alternate", TacticalTrace.code(sight.target().getUUID()), "rounds", g.loadedRounds(),
                    "fullRangeAllowed", fullRange, "distance", p.distanceTo(sight.target()));
            opportunity.aiming(plan, m.id, now);
        }
        if (acquire && g.canFire() && g.shootCooldownMs() <= 0 && now >= m.nextShot
                && (close || plan == null || ready(m, p, g, now) && g.gunId().toString().equals(weapons.get(m.id))
                && OverwatchOpportunity.spare(g.loadedRounds(), g.capacity()))) {
            var result = FireControl.firePersonal(level, e, m, p, now, sight);
            if (plan != null && fired(result)) {
                if (!close) {
                    opportunity.claim(plan, m.id);
                    opportunity.fired(result == FireControl.Outcome.LAST_SHOT);
                }
            }
            if (result == FireControl.Outcome.LAST_SHOT || result == FireControl.Outcome.END) m.defence.aimSince = -1;
        }
        return true;
    }

    private static LeaderlessAdvance.Scope transferScope(Encounter e, Encounter.Member m, Pillager p) {
        return LeaderlessAdvance.scope(e, m, p.isAlive() && !p.isNoAi() ? p.getUUID() : null);
    }

    /** A transfer can follow a fresh observation, never a hit sector or the hidden target's position. */
    static Vec3 transferPoint(Encounter e, LeaderlessAdvance.Scope scope, TaczGunAdapter.State gun,
                              boolean fit, boolean readyToMove, boolean danger, long now) {
        if (e.target == null || e.lastSeen == null || gun == null || !scope.equipped(
                Perception.classify(gun.gunId().toString()), fit, readyToMove, gun.loadedRounds(),
                danger, now, e.seenAt, FRESH)) return null;
        var report = e.cover.observed(e.target, now, FRESH);
        return report == null ? null : new Vec3(report.x(), report.y(), report.z());
    }

    final RearAmbush.Board rearBoard = new RearAmbush.Board();

    /** A stationary gun may react under pressure, not take over a movement or fire lease.
     * Keep this separate from recovery: neither a hit nor a near miss authorises movement. */
    private boolean closePost(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        return managed && !emergency && e.arena && !e.playerMode() && e.rival != null && e.target != null
                && !e.withdrawing() && !e.waiting() && !e.paused() && !e.reactingToFirstContact(now)
                && CloseThreat.idle(plan != null, currentPlan(e) && now >= plan.issuedAt()
                && now - plan.issuedAt() < plan.leaseTicks(), order(m.id))
                && !station.owns(m.id) && !longGuns.active(m.id) && !evading.contains(m.id) && m.peek == null
                && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id) && !m.id.equals(extra)
                && !openReloading(m.id) && !rejoining(m.id) && !exposing(m.id) && understudy.order() == null
                && preparation.order() == null && recoveryMove.active() == null && prepareAborted != now && recoveryEnded != now
                && !m.wounded.active() && m.local != null && p.isAlive() && !p.isNoAi() && m.reloadStarted < 0
                && (!m.role.needsWarningShot() || m.warned) && m.movement.canShoot() && !p.isSprinting()
                && now >= m.relocateUntil && p.getNavigation().isDone() && still(m, p) && fit(p)
                && HazardSensor.cool(level, p.blockPosition());
    }

    private boolean closeGun(Encounter e, Encounter.Member m, Pillager p, TaczGunAdapter.State gun,
                             long now, boolean follow) {
        return operable(m, gun) && gun.gunId() != null && (plan == null || gun.gunId().toString().equals(weapons.get(m.id)))
                && RearAmbush.eligible(m.role, true, fit(p), ready(m, p, gun, now)
                        || follow && m.defence.rear.tracking(e.target, now), gun.loadedRounds(),
                        gun.reloading(), !m.movement.canShoot() || p.isSprinting(), false);
    }

    private boolean rearCheck(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (closePost(level, e, m, p, now)) {
            var gun = TaczGunAdapter.snapshot(p).orElse(null);
            if (closeGun(e, m, p, gun, now, true)
                    && m.defence.rear.intercept(level, e, m, p, now, rearBoard, ready(m, p, gun, now))) return true;
        }
        boolean free = managed && localRecovery() && plan == null && order(m.id) == null && !emergency
                && e.arena && !e.playerMode() && e.rival != null && e.target != null && !e.withdrawing()
                && !e.waiting() && !e.paused() && !e.reactingToFirstContact(now) && now >= e.threatUntil
                && !station.owns(m.id) && !longGuns.active(m.id) && !evading.contains(m.id) && m.peek == null
                && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id) && !m.id.equals(extra)
                && !openReloading(m.id) && !rejoining(m.id) && !exposing(m.id) && understudy.order() == null
                && recoveryMove.active() == null && prepareAborted != now && recoveryEnded != now
                && !m.wounded.active() && m.local != null && p.isAlive() && !p.isNoAi()
                && (!m.role.needsWarningShot() || m.warned);
        var g = free ? TaczGunAdapter.snapshot(p).orElse(null) : null;
        if (g == null || !RearAmbush.eligible(m.role, free, fit(p), ready(m, p, g, now), g.loadedRounds(),
                m.reloadStarted >= 0 || g.reloading(), !m.movement.canShoot() || p.isSprinting(),
                pinned(m, now) || !HazardSensor.cool(level, p.blockPosition()))) {
            m.defence.rear.cancel(p);
            return false;
        }
        return m.defence.rear.run(level, e, m, p, now, rearBoard);
    }

    private boolean personalFire(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var a = order(m.id);
        if (a != null && a.duty() != OVERWATCH || occupied(m.id) || m.peek != null || m.wounded.active()
                || m.local == null || m.reloadStarted >= 0 || m.fieldReload.moving() || e.target == null
                || e.withdrawing() || e.reactingToFirstContact(now) || e.conflict.evacuating(m.id)
                || !fit(p) || now < m.relocateUntil || m.terrain.front.exposed(level, e, m, p, now)) return false;
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        if (!operable(m, gun) || gun.loadedRounds() <= 0 || !gun.canFire() || gun.shootCooldownMs() > 0
                || now < m.nextShot && m.aimSince < 0 || !FireControl.clearShot(level, e, m, p, now)) return false;
        GunnerBrain.stop(m, p);
        shoot(level, e, m, p, now, false, false);
        return true;
    }

    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (rearCheck(level, e, m, p, now)) return true;
        var scope = LeaderlessAdvance.reliefScope(transferScope(e, m, p), m.role, m.id.equals(e.captain),
                !m.wounded.active() && m.missingSince < 0 && m.reloadStarted < 0,
                noPlan.relieving(now, e.captain, e.target, e.command));
        if (e.arena && scope.independent() && m.reloadStarted >= 0 && p.isAlive()) {
            longGuns.release(m, p, evading.contains(m.id));
            GunnerBrain.stop(m, p);
            return true;
        }
        // Every 8-tick survey coincides with the 4-tick personal scan. Give a stationary gun
        // one scan before departure; do not survey twice, fire on the run or cancel a live leg.
        boolean survey = scope.wave(now, m.slot);
        boolean checkedDefence = managed && localRecovery() && !longGuns.active(m.id) && survey;
        if (checkedDefence && defend(level, e, m, p, now)) return true;
        var post = order(m.id);
        boolean watch = post != null && post.duty() == OVERWATCH && currentPlan(e) && plan.phase() == HOLD_FIRE
                && now >= plan.issuedAt() && now - plan.issuedAt() < plan.leaseTicks() && m.weapon != null
                && m.weapon.equals(weapons.get(m.id));
        var stationFocus = e.target != null ? e.target : station.focus(m.id);
        boolean clear = stationFocus != null && (m.role == Role.RIFLEMAN || m.role == Role.MACHINE_GUNNER
                || m.role == Role.CAPTAIN && !watch)
                && !longGuns.active(m.id) && !longGuns.anchoring(m.id, stationFocus, now)
                && !busyRecovery(m, now) && !m.defence.checkingSide(now) && m.defence.aimSince < 0
                && !evading.contains(m.id) && !m.defence.rear.tracking(stationFocus, now);
        boolean available = clear && e.target != null && (watch || localRecovery() && post == null && plan == null);
        // A refreshed HOLD may omit a spare gun. Never borrow a live fire, reload or move assignment,
        // or credit the mover itself to the new plan's minimum fire.
        boolean sparePost = clear && station.owns(m.id) && (watch || post == null) && currentPlan(e)
                && plan.phase() == HOLD_FIRE && covered(level, e, null, now, m.id, FloorUse.LIVE);
        if (managed && !emergency && preparation.order() == null && understudy.order() == null
                && !m.defence.checkingSide(now) && m.defence.aimSince < 0 && personalFire(level, e, m, p, now)) return true;
        if (station.run(level, e, m, p, now, available, clear && (post == null || watch), sparePost, point -> plan != null
                ? sparePost || !station.owns(m.id) && watch && SupportStation.spare(post.duty(), true,
                        covered(level, e, null, now, m.id, FloorUse.LIVE))
                : stationaryAlly(level, e, m, point, now, station.owns(m.id)) != null)) {
            if (station.covering(m.id) && !m.terrain.front.exposed(level, e, m, p, now))
                coverAdvance(level, e, m, p, TaczGunAdapter.snapshot(p).orElse(null), now, true);
            return true;
        }
        boolean anchoring = scope == LeaderlessAdvance.Scope.NO_PLAN && longGuns.anchoring(m.id, e.target, now);
        if (longGuns.active(m.id) || survey && !anchoring) {
            boolean free = managed && localRecovery() && e.arena && e.target != null && !e.paused() && !e.waiting()
                    && !e.withdrawing() && !e.reactingToFirstContact(now) && prepareAborted != now && recoveryEnded != now
                    && extra == null && exposure == null && rejoin == null && understudy.order() == null
                    && (open == null || open.active() == null) && !openReloading(m.id) && !rejoining(m.id)
                    && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id);
            if (free && !m.defence.checkingSide(now) && !evading.contains(m.id) && !busyRecovery(m, now)
                    && (scope.independent() || (scope == LeaderlessAdvance.Scope.NO_PLAN || scope == LeaderlessAdvance.Scope.RELIEF)
                    && (!station.deploying(now) || longGuns.active(m.id)) && baseGunFree(level, e, m, p, now))) {
                var g = TaczGunAdapter.snapshot(p).orElse(null);
                if (g != null && p.isAlive() && !p.isNoAi() && fit(p)
                        && scope.emptyReload(Perception.classify(g.gunId().toString()), g.loadedRounds())) {
                    longGuns.release(m, p, false);
                    GunnerBrain.stop(m, p);
                    FireControl.startIndependentFieldReload(level, e, m, p, now);
                    return true;
                }
                var point = g == null ? null : transferPoint(e, scope, g, p.isAlive() && !p.isNoAi() && fit(p),
                        ready(m, p, g, now) || longGuns.continuingRun(m, e.target, g, now)
                                || longGuns.coolingWalk(m, e.target, g, now),
                        now < e.threatUntil || !HazardSensor.cool(level, p.blockPosition()), now);
                if (point != null) {
                    int range = FireControl.range(m.role, e.environment);
                    if (direct(level, e, m, p)) {
                        if (longGuns.active(m.id)) TacticalTrace.log(level, e, m,
                                scope == LeaderlessAdvance.Scope.LONE_CAPTAIN ? "LAST_SURVIVOR_IN_RANGE"
                                        : scope.independent() ? "LEADER_GUN_ENGAGE" : "NO_PLAN_IN_RANGE",
                                "focus", TacticalTrace.code(e.target), "range", range, "pos", p.position());
                    } else if (scope.approach(p.getEyePosition().distanceTo(point), range,
                            () -> FireControl.laneFrom(level, e, p, p.getEyePosition(), point))
                            && (scope != LeaderlessAdvance.Scope.LONE_CAPTAIN
                            || CombatTarget.valid(level, e, p, CombatTarget.resolve(level, e)))
                            && longGuns.walk(level, e, m, p, point, range, now, scope,
                            scope == LeaderlessAdvance.Scope.NO_PLAN ? pairForWalk(level, e, m, p, g, range, now) : null)) {
                        if (longGuns.anchor(m.id) != null) coverAdvance(level, e, m, p, g, now, true);
                        return true;
                    }
                }
            }
            longGuns.release(m, p, evading.contains(m.id));
        }
        if (!managed && !exposing(m.id)) return false;
        if (!emergency && (recoveryMove.active() != null || recoveryEnded == now)) {
            if (evading.contains(m.id)) return true;
            if (recoveryMove.active() != null && recoveryMove.active().mover().equals(m.id)) runRecovery(level, e, m, p, now);
            else if (!personalFire(level, e, m, p, now)) {
                GunnerBrain.stop(m, p);
                lower(m, p);
                FireControl.service(level, e, m, p, now, false);
            }
            return true;
        }
        if (!emergency && (preparation.order() != null || prepareAborted == now)) {
            if (preparation.order() != null && !preparation.order().guns().containsKey(m.id)
                    && personalFire(level, e, m, p, now)) return true;
            prepare(level, e, m, p, now);
            return true;
        }
        if (plan != null && (!issuer.equals(e.captain) || !focus.equals(e.target) || e.withdrawing()
                || SquadManager.loaded(level, e, issuer) == null)) end(level, e, "command_interrupted");
        if (openReloading(m.id)) {
            executeOpen(level, e, m, p, now);
            return true;
        }
        if (rejoining(m.id)) {
            runRejoin(m, p, now);
            return true;
        }
        if (!emergency && understudy.order() != null && understudy.order().guns().containsKey(m.id)) {
            prepare(level, e, m, p, now);
            return true;
        }
        if (exposing(m.id)) {
            if (plan != null && !covered(level, e, null, now)) {
                if (TacticalTrace.enabled()) TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_FLOOR",
                        "plan", plan.issuedAt(), "focus", focus, "audit", floorAudit(level, e, now));
                exposure.withdraw(level, e, now, "floor_lost");
            }
            if (exposure.execute(level, e, m, p, now)) exposure = null;
            return true;
        }
        if (m.id.equals(extra)) {
            GunnerBrain.stop(m, p);
            lower(m, p);
            FireControl.service(level, e, m, p, now, false);
            return true;
        }
        var a = order(m.id);
        // Continue an existing short-gun station, never start an unassigned push on a fire order.
        // MOVE still checks its real support floor in move(); emergencies and reloads retain priority.
        if (!emergency && !evading.contains(m.id) && (a == null || a.duty() == SUPPRESS || a.duty() == OVERWATCH)
                && e.shortRange.forwardAssigned(m, now) && e.shortRange.forwardHold(level, e, m, p, now, true)) return true;
        if (!checkedDefence && a == null && defend(level, e, m, p, now)) return true;
        if (a != null && a.duty() == OVERWATCH && (m.role == Role.RIFLEMAN || m.role == Role.MACHINE_GUNNER)
                && defend(level, e, m, p, now)) return true;
        // Idle/recovery short guns may act before the unconditional stationary fallback. No support receipt.
        if (!emergency && !evading.contains(m.id) && (a == null || a.duty() == OVERWATCH)
                && e.shortRange.tick(level, e, m, p, now, true)) return true;
        // Never borrow a formal gun, including OVERWATCH, even after the fire floor was met.
        if (plan == null && a == null && !emergency && !evading.contains(m.id) && !busyRecovery(m, now)
                && understudy.order() == null && !watches.containsKey(m.id) && !awaitingRearm.containsKey(m.id)
                && !longGuns.active(m.id) && e.monsters.tick(level, e, m, p, now)) return true;
        if (a == null && canPeek(m.id) && m.peek != null && m.peek.assignment.member().purpose() == CoverTactics.Purpose.STATION) {
            if (m.peek.tick(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false)) return true;
        }
        if (plan == null && !emergency && !anchoring && e.openLine.walk(level, e, m, p, now)) {
            if (!coverAdvance(level, e, m, p, TaczGunAdapter.snapshot(p).orElse(null), now, true)) lower(m, p);
            return true;
        }
        if (m.peek != null) m.peek.cancel(level, e, m, p, now, "phase_owner", false);
        if (a != null && a.duty() == MOVE) { move(level, e, m, p, a, now); return true; }
        if (!emergency && !evading.contains(m.id) && (a == null || a.duty() != RELOAD)
                && m.terrain.front.recover(level, e, m, p, now)) return true;
        GunnerBrain.stop(m, p);
        if (a != null && a.activeFire()) shoot(level, e, m, p, now, a.duty() == SUPPRESS, false);
        else if (a != null && a.duty() == RELOAD) {
            lower(m, p);
            FireControl.service(level, e, m, p, now, true);
        } else if (plan != null && a == null && !emergency && currentPlan(e) && still(m, p)
                && (m.role == Role.RIFLEMAN || m.role == Role.MACHINE_GUNNER)
                && !m.terrain.front.exposed(level, e, m, p, now) && !direct(level, e, m, p)
                && coverAdvance(level, e, m, p, TaczGunAdapter.snapshot(p).orElse(null), now, false)) {
            // An unassigned spare only; no plan receipt and no borrowing the minimum fire team.
            return true;
        } else if (!emergency && fit(p) && !occupied(m.id) && (a == null || a.duty() == OVERWATCH)) {
            // Unlinked / recovery self-defence, or the original non-live warning. Never count these as support.
            shoot(level, e, m, p, now, false, false);
        } else {
            lower(m, p);
            if (!emergency) FireControl.service(level, e, m, p, now, false);
        }
        return true;
    }
}
