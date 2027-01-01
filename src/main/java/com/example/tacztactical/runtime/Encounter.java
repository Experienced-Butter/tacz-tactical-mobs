package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.ContactReactionPolicy;
import com.example.tacztactical.core.HitTracker;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WeaponKnowledge;
import com.example.tacztactical.core.conflict.ForceBalancePolicy;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.DoctrineProfile;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import com.example.tacztactical.core.strategy.WeaponHandling;
import com.example.tacztactical.core.team.SquadCommand;
import com.example.tacztactical.core.team.ShortRangePolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server thread only. Neither the encounter nor its members retain level/entity references. */
final class Encounter {
    enum TargetKind { PLAYER, SQUAD }
    static final int NETHER_WAIT = 200;
    static final int OFFLINE_RETENTION = 20 * 60 * 60 * 24;
    final UUID id;
    final UUID faction;
    final TacticalDoctrine doctrine;
    final DoctrineProfile profile;
    final boolean arena;
    TargetKind targetKind;
    UUID rival; // Encounter UUID, not the currently focused member UUID.
    int confirmedHits, lostShots, lostReloads;
    boolean withdrawn;
    final Vec3 anchor;
    final int initialSize;
    final Map<UUID, Member> members = new LinkedHashMap<>();
    // Not a readiness filter. Unloaded, isolated or wounded line troops still count for completeness.
    Set<UUID> maneuverRoster() {
        var ids = new LinkedHashSet<UUID>();
        for (var m : members.values()) if (m.role != Role.SNIPER) ids.add(m.id);
        return ids;
    }
    final Set<UUID> participants = new LinkedHashSet<>();
    final HitTracker hits = new HitTracker();
    final transient CoverCoordinator cover = new CoverCoordinator();
    final transient StalemateBreaker breaker = new StalemateBreaker();
    transient CoverConflictDirector conflict = new CoverConflictDirector();
    transient TeamPhaseDirector phase = new TeamPhaseDirector();
    transient boolean soloCaptain;
    final transient ShortRangeCombat shortRange = new ShortRangeCombat();
    final transient MonsterDefense monsters = new MonsterDefense();
    transient OpenLineDirector openLine = new OpenLineDirector();
    final transient AdvanceCoordinator advance = new AdvanceCoordinator();
    /** Team-owned command identity. Never stored on the captain entity; null after decapitation. */
    transient SquadCommand squadCommand;
    transient BattleEnvironment environment = BattleEnvironment.of(EnvironmentKind.OPEN);
    transient Directive directive;
    transient long engagedSince = -1, lastHitAt = -1, lastVisualAt = -1;
    transient long lastIncomingHitAt = -1;
    transient long contactReactionUntil = -1;
    transient int progressHits;
    transient int enemyInitialSize = 1;
    transient double inflictedDamage;
    transient long nextForceTrace;
    private transient UUID forceOpponent;
    private final transient Map<UUID, Double> damageByVictim = new LinkedHashMap<>();
    UUID target, captain;
    CombatState state = CombatState.PATROL;
    Vec3 lastSeen, clue, rear;
    long seenAt = -1, alertUntil, searchUntil, waitUntil, pausedAt = -1, withdrawUntil;
    long threatUntil, nextOrder, holdUntil;
    boolean settled, lostSpecialist, unloadPending;
    CommandState command;
    WeaponKnowledge reports;
    int orderIndex, leg;
    Vec3 scoutPoint, proposedRear;
    int checkedRoutes;

    /** The roster (including injured and detached members), not the set of ready weapons. */
    boolean loneCaptain(boolean alive) {
        return alive && members.size() == 1 && captain != null && members.containsKey(captain)
                && members.get(captain).role == Role.CAPTAIN;
    }

    void disbandForSolo(ServerLevel level, long now) {
        command = null;
        directive = null;
        disbandSquadCommand(level, now, "solo_captain");
        if (soloCaptain) return;
        soloCaptain = true;
        holdUntil = contactReactionUntil = -1;
        // Invalidate even paused/queued leases. The hand token is observation only, not an order.
        var old = phase;
        phase = new TeamPhaseDirector();
        var feed = old.openFeeds.get(captain);
        if (feed != null) phase.openFeeds.put(captain, feed);
        conflict = new CoverConflictDirector();
        openLine = new OpenLineDirector();
        var m = members.get(captain);
        m.advancePermit = false;
        m.nextMove = now;
        m.aimSince = -1;
        m.burst = 0;
    }

    void openSquadCommand(ServerLevel level, UUID captainId, long now) {
        if (squadCommand != null && squadCommand.active()) throw new IllegalStateException("command already active");
        squadCommand = SquadCommand.open(id, captainId, now);
        if (level != null) TacticalTrace.log(level, this, null, "SQUAD_COMMAND_OPEN",
                "command", squadCommand.id(), "captain", captainId, "at", now);
    }

    boolean disbandSquadCommand(ServerLevel level, long now, String reason) {
        var command = squadCommand;
        if (command == null || !command.disband(now, reason)) return false;
        if (level != null) TacticalTrace.log(level, this, null, "SQUAD_COMMAND_DISBAND",
                "command", command.id(), "captain", command.captainId(), "openedAt", command.openedAt(),
                "at", command.disbandedAt(), "reason", command.disbandReason());
        if (squadCommand == command) squadCommand = null;
        return true;
    }

    Encounter(UUID id, Vec3 anchor, int initialSize) {
        this(id, anchor, initialSize, id, TacticalDoctrine.defaultDoctrine(), false);
    }

    Encounter(UUID id, Vec3 anchor, int initialSize, UUID faction, TacticalDoctrine doctrine, boolean arena) {
        this.id = id;
        this.faction = faction;
        this.doctrine = doctrine;
        this.profile = DoctrineCatalog.profile(doctrine);
        this.arena = arena;
        targetKind = arena ? TargetKind.SQUAD : TargetKind.PLAYER;
        this.anchor = anchor;
        this.initialSize = initialSize;
    }

    Member add(UUID uuid, Role role) {
        Member member = new Member(uuid, role, members.size());
        members.put(uuid, member);
        if (role == Role.CAPTAIN) captain = uuid;
        return member;
    }

    // Arena session only. Never an AI slot, a command recipient, or part of the saved participant ledger.
    final java.util.Set<UUID> humans = new java.util.LinkedHashSet<>();
    int playerKills, playerDeaths;
    private transient long focusChangedAt = -1;

    // Only used for a live player focus. Re-observation does not restart this grace period.
    boolean settlingFocus(long now) {
        return focusChangedAt >= 0 && now >= focusChangedAt && now - focusChangedAt < 20;
    }

    boolean combatant(UUID id) {
        return id != null && (members.containsKey(id) || arena && humans.contains(id));
    }

    boolean playerMode() { return targetKind == TargetKind.PLAYER && !arena; }
    boolean hostile(Encounter other) {
        return other != null && !id.equals(other.id) && !faction.equals(other.faction) && arena == other.arena;
    }
    boolean paused() { return playerMode() && pausedAt >= 0; }
    boolean waiting() { return playerMode() && state == CombatState.WAITING; }
    boolean withdrawing() { return state == CombatState.WITHDRAWING; }
    boolean reactingToFirstContact(long now) { return ContactReactionPolicy.active(now, contactReactionUntil); }
    // The estimate follows the opposing squad, not the current target within its roster.
    void beginForceEstimate(UUID opponent, int size) {
        if (opponent != null && opponent.equals(forceOpponent)) return;
        forceOpponent = opponent;
        enemyInitialSize = size;
        inflictedDamage = 0;
        damageByVictim.clear();
        nextForceTrace = 0;
    }

    /** Post-mitigation damage may include overkill; it cannot injure another member on paper. */
    void recordDamage(UUID victim, double damage) {
        if (!(damage > 0) || !Double.isFinite(damage)) return;
        double before = damageByVictim.getOrDefault(victim, 0.0);
        double after = Math.min(playerMode() ? ForceBalancePolicy.PLAYER_HP : ForceBalancePolicy.PILLAGER_HP,
                before + damage);
        damageByVictim.put(victim, after);
        inflictedDamage += after - before;
    }

    String code() { return id.toString().substring(0, 6); }
    int shots() { return lostShots + members.values().stream().mapToInt(m -> m.shots).sum(); }
    int reloads() { return lostReloads + members.values().stream().mapToInt(m -> m.reloads).sum(); }

    /** Count only confirmed impacts, never rounds fired or the rival's current health. */
    void trackProgress(long now) {
        if (paused() || waiting()) return;
        if (engagedSince < 0) {
            engagedSince = now;
            // Ordinary squads can be restored with lifetime totals but no transient clock.
            if (!arena) progressHits = confirmedHits;
        }
        if (confirmedHits > progressHits) lastHitAt = now;
        progressHits = confirmedHits;
        // A hit sector also writes seenAt; it is not a visual report.
        if (lastSeen != null && seenAt >= 0 && seenAt <= now) lastVisualAt = Math.max(lastVisualAt, seenAt);
    }

    long sinceContact(long now, long sample) {
        return engagedSince < 0 ? 0 : Math.max(0, now - Math.max(sample, engagedSince));
    }

    /** Actual damage either dealt or received resets the mutual-quiet clock. No inferred hits. */
    long mutualQuietTicks(long now) {
        long last = Math.max(engagedSince, Math.max(lastHitAt, lastIncomingHitAt));
        return last < 0 || now < last ? 0 : now - last;
    }

    /** linked includes a live, loaded captain within radio range. Never use a queued or expired grouping. */
    Directive directiveFor(long now, boolean linked) {
        return directive != null && directive.coordinated() && command != null && command.type() == directive.order()
                && command.canStart(now, captain != null, linked) && !withdrawing() && now >= holdUntil ? directive : null;
    }

    boolean awaitingDirective(long now, boolean linked) {
        return linked && environment.kind() != EnvironmentKind.OPEN && captain != null && directive != null
                && directive.coordinated() && command != null && command.type() == directive.order()
                && !withdrawing() && now >= holdUntil && now >= command.issuedTick() && now < command.deliveryTick();
    }

    /** Lock to the opposing roster without exposing its members' positions. An impact by a
     * second shooter must not reset every gunner's aim or cancel an order every tick. */
    void oppose(Encounter enemy, UUID memberId, long now) {
        if (!hostile(enemy) || !enemy.combatant(memberId) || paused() || waiting()
                || state == CombatState.ENDED || (arena && rival != null && !rival.equals(enemy.id))) return;
        beginForceEstimate(enemy.id, enemy.members.size());
        if (targetKind == TargetKind.SQUAD && enemy.id.equals(rival) && enemy.combatant(target)) {
            // The player path here is a validated positive damage event, not a roster scan.
            // Preserve AI-vs-AI locks and give a new human focus time to finish aiming.
            if (CombatTarget.isOpponent(this, enemy, memberId) && !memberId.equals(target)
                    && (!enemy.humans.contains(target) || !settlingFocus(now))) engage(memberId, now);
            return;
        }
        targetKind = TargetKind.SQUAD;
        rival = enemy.id;
        participants.clear();
        unloadPending = false;
        engage(memberId, now);
    }

    /** No live AI replacement. Wait for real sight or impact; do not reset battle/withdrawal accounting. */
    void loseArenaFocus() {
        if (!arena || target == null) return;
        target = null;
        focusChangedAt = -1;
        lastSeen = clue = null;
        seenAt = lastVisualAt = -1;
        clearOrders();
        reports = null;
        for (Member m : members.values()) {
            m.forgetContact();
            m.local = null;
        }
        if (!withdrawing() && state != CombatState.ENDED) state = CombatState.SEARCH;
    }

    void engage(UUID opponent, long now) {
        if (opponent == null || paused() || waiting() || state == CombatState.ENDED) return;
        boolean firstContact = target == null;
        if (playerMode()) beginForceEstimate(opponent, 1);
        if (engagedSince < 0) trackProgress(now);
        if (!opponent.equals(target)) {
            if (firstContact) contactReactionUntil = ContactReactionPolicy.retreatUntil(now);
            target = opponent;
            focusChangedAt = now;
            lastSeen = clue = null;
            seenAt = lastVisualAt = -1;
            clearOrders();
            reports = new WeaponKnowledge(opponent);
            for (Member m : members.values()) {
                m.forgetContact();
                m.local = new WeaponKnowledge(opponent);
            }
        }
        if (playerMode()) participants.add(opponent);
        if (!withdrawing()) state = CombatState.ENGAGED;
        alertUntil = now + 20;
        // Both player-facing and squad-facing encounters need a bounded search window.
        // Arena matches ignore it so their own timeout/score rules arbitrate the result.
        if (!arena) searchUntil = now + (captain == null ? 180 : 300);
    }

    void patrol() {
        target = null;
        beginForceEstimate(null, arena ? 0 : 1);
        if (!arena) {
            targetKind = TargetKind.PLAYER;
            rival = null;
        }
        state = CombatState.PATROL;
        engagedSince = lastHitAt = lastVisualAt = -1;
        lastIncomingHitAt = -1;
        contactReactionUntil = -1;
        progressHits = confirmedHits;
        orderIndex = 0;
        reports = null;
        clearOrders();
        lastSeen = clue = rear = null;
        alertUntil = searchUntil = waitUntil = withdrawUntil = 0;
        seenAt = -1;
        participants.clear();
        for (Member m : members.values()) {
            hits.removeMember(m.id);
            m.local = null;
            m.warned = false;
            m.fallback = null;
            m.fallbackUntil = m.hurtUntil = 0;
            m.forgetContact();
        }
        advance.reset(this);
    }

    void suspend(long now) {
        if (!playerMode() || paused()) return;
        pausedAt = now;
        interrupt();
    }

    void resume(long now) {
        if (!paused()) return;
        long delta = Math.max(0, now - pausedAt);
        if (engagedSince >= 0) engagedSince += delta;
        if (lastHitAt >= 0) lastHitAt += delta;
        if (lastVisualAt >= 0) lastVisualAt += delta; // Do not freshen the actual sight sample (seenAt).
        if (waiting()) waitUntil += delta;
        alertUntil += delta;
        searchUntil += delta;
        for (Member m : members.values()) {
            if (m.missingSince >= 0) m.missingSince += delta;
        }
        pausedAt = -1;
    }

    void enterNether(long now, int waitTicks) {
        if (!playerMode() || waiting()) return;
        interrupt();
        state = CombatState.WAITING;
        waitUntil = now + (waitTicks > 0 ? waitTicks : NETHER_WAIT);
    }

    void returnHome(long now) {
        if (!waiting() || paused() || now >= waitUntil) return;
        waitUntil = 0;
        state = CombatState.ENGAGED;
        alertUntil = now + 20;
        searchUntil = now + 180;
        for (Member m : members.values()) m.missingSince = -1;
    }

    /** Bounded search for non-arena encounters. Arena matches keep their own timeout/score rules. */
    boolean expireSearch(long now) {
        if (arena || target == null || state == CombatState.PATROL || now < searchUntil) return false;
        patrol();
        return true;
    }

    void clearCommand() {
        command = null;
        directive = null;
        scoutPoint = null;
    }

    void clearOrders() {
        clearCommand();
        proposedRear = null;
        checkedRoutes = 0;
        nextOrder = threatUntil = holdUntil = 0;
    }

    private void interrupt() {
        unloadPending = false;
        clearOrders();
        if (withdrawing()) {
            state = CombatState.SEARCH;
            rear = null;
            withdrawUntil = 0;
        }
        for (Member m : members.values()) m.forgetContact();
    }

    /** The key is scoped to this squad and shooter. Pellets can arrive on different ticks. */
    HitTracker.Result hit(Member m, WeaponCategory category, long firedAt, long now) {
        return hit(target, m, category, firedAt, now);
    }

    HitTracker.Result hit(UUID shooter, Member m, WeaponCategory category, long firedAt, long now) {
        long trigger = firedAt >= 0 && firedAt <= now ? firedAt : now;
        var result = hits.recordHit(shooter, m.id, m.role, category, trigger, now);
        if (result.counted()) lastIncomingHitAt = now;
        m.hurtUntil = now + 40;
        if (arena) m.incoming = shooter;
        if (result.escalated() && !withdrawing()) {
            if (captain != null) {
                threatUntil = now + 80;
                nextOrder = now + 4;
            }
            m.nextMove = now;
            m.relocateUntil = now + 22;
        }
        return result;
    }

    static final class Member {
        private static final WeaponHandling UNKNOWN_HANDLING = new WeaponHandling(0, 0, 0, 0);
        final UUID id;
        final Role role;
        final int slot;
        final HazardSensor hazards = new HazardSensor();
        final transient TerrainWalker terrain = new TerrainWalker();
        final transient PersonalThreat defence = new PersonalThreat();
        final transient WoundedCombat wounded = new WoundedCombat();
        transient PeekController peek;
        transient UUID incoming;
        transient int playerCursor;
        transient int coverCursor;
        transient int searchLeg;
        transient long searchSince = -1;
        transient long coverAfter, unavailableAt, avoidUntil;
        transient String avoidCover;
        transient boolean noProne;
        transient Vec3 reactionGoal;
        // Tactical sprint gait: windup resets on entry and sharp reroutes; never saved.
        transient boolean runGaitActive, runTurning;
        transient long runTurnUntil;
        transient float runHeading;
        transient long directFireSince = -1;
        transient ShortRangePolicy.Mode shortMode = ShortRangePolicy.Mode.TEAM;
        transient Vec3 shortStep;
        transient long nextDirectional;
        transient long secondarySightAt = -1;
        transient long advanceLease, lastAdvanceAt = Long.MIN_VALUE;
        transient boolean advancePermit = true, advanceBoundStarted;
        transient double nearMissStress;
        transient int nearMisses;
        transient long peekHoldUntil, nearMissTraceAt = -1;
        // Derived from the actual main hand, never saved or inferred from the role.
        private transient WeaponHandling weaponHandling = UNKNOWN_HANDLING;
        transient String weapon;
        MovementState movement = MovementState.WALK;
        WeaponKnowledge local;
        Vec3 sight, fallback;
        long sightAt = -1, aimSince = -1, nextShot, nextMove, hurtUntil, relocateUntil, fallbackUntil;
        long perceptionTask, missingSince = -1, nextDraw, nextGuard;
        double targetSpeed, visibility = 1;
        int burst, shots, reloads, candidateCursor;
        boolean warned, needsDraw, aiming, prone;
        // Diagnostics are transient and never participate in the combat protocol or SavedData.
        long readyAim = -1, reloadStarted = -1;
        final FieldReload fieldReload = new FieldReload();
        final SniperPositioner sniper = new SniperPositioner();
        int beforeReload;
        String reloadWeapon, lastFailure;

        Member(UUID id, Role role, int slot) {
            this.id = id;
            this.role = role;
            this.slot = slot;
        }

        WeaponHandling handling() { return weaponHandling; }

        boolean updateHandling(String gunId, WeaponHandling sample) {
            if (sample.weightKg() <= 0 && sample.aimSeconds() <= 0) sample = UNKNOWN_HANDLING;
            if (gunId.equals(weapon) && sample.equals(weaponHandling)) return false;
            weapon = gunId;
            weaponHandling = sample;
            return true;
        }

        void forgetContact() {
            searchLeg = 0;
            searchSince = -1;
            sight = null;
            sightAt = aimSince = -1;
            secondarySightAt = -1;
            targetSpeed = 0;
            visibility = 1;
            reactionGoal = null;
            burst = 0;
            nextMove = relocateUntil = 0;
            nearMissStress = 0;
            nearMisses = 0;
            peekHoldUntil = 0;
            nearMissTraceAt = -1;
        }
    }
}
