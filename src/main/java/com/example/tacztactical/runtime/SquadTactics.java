package com.example.tacztactical.runtime;

import com.example.tacztactical.core.BeliefField;
import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.conflict.ForceBalancePolicy;
import com.example.tacztactical.core.conflict.ForceBalancePolicy.Decision;
import com.example.tacztactical.core.conflict.ForceBalancePolicy.Enemy;
import com.example.tacztactical.core.conflict.ForceBalancePolicy.Own;
import com.example.tacztactical.core.conflict.ForceBalancePolicy.Recommendation;
import com.example.tacztactical.core.doctrine.DoctrineProfile;
import com.example.tacztactical.core.strategy.StrategicAdvisor;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Snapshot;
import com.example.tacztactical.core.terrain.TerrainMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Set;
import java.util.function.ToDoubleFunction;

final class SquadTactics {
    private SquadTactics() {}

    static boolean allowWithdrawal(Decision decision, boolean configured) {
        return decision != Decision.WITHDRAW_TEAM || configured;
    }

    static boolean teamWithdrawalEnabled() {
        return !TacticalConfig.SPEC.isLoaded() || TacticalConfig.ENABLE_TEAM_WITHDRAWAL.get();
    }

    static boolean reviewDue(Encounter e, long now) {
        return e.captain != null && now >= e.holdUntil && (e.proposedRear != null || now == e.nextOrder
                || Math.floorMod(now + e.id.hashCode(), 10) == 0);
    }

    static Snapshot snapshot(Encounter e, long now, boolean leaderAlive, ToDoubleFunction<Encounter.Member> health) {
        var review = review(e, now, leaderAlive, health);
        return review == null ? null : review.snapshot();
    }

    record Review(Snapshot snapshot, Own own, boolean breach, boolean withdrawing) {
        Recommendation recommend(Enemy enemy, boolean escapeRoute) {
            return ForceBalancePolicy.decide(own, enemy, escapeRoute, withdrawing);
        }
    }

    /** Sample each friendly once. A missing member is not a casualty: defer the whole review. */
    static Review review(Encounter e, long now, boolean leaderAlive, ToDoubleFunction<Encounter.Member> health) {
        var roles = new ArrayList<Role>(e.members.size());
        double[] fractions = new double[e.members.size()];
        for (var m : e.members.values()) {
            double fraction = health.applyAsDouble(m);
            if (!Double.isFinite(fraction) || fraction < 0) return null;
            fractions[roles.size()] = Math.min(1, fraction);
            roles.add(m.role);
        }
        var captain = e.members.get(e.captain);
        boolean canLead = leaderAlive && captain != null && captain.role == Role.CAPTAIN;
        Own own = ForceBalancePolicy.measure(e.initialSize, roles, canLead, fractions);
        var snapshot = new Snapshot(e.initialSize, roles, canLead, own.meanHealth(), own.minHealth(), own.critical(),
                e.command != null && e.command.canStart(now, canLead, true) ? e.command.type() : null,
                e.orderIndex, e.state == CombatState.SEARCH || e.lastSeen == null,
                e.sinceContact(now, e.lastVisualAt), e.sinceContact(now, e.lastHitAt), now < e.threatUntil);
        boolean breach = e.lastSeen != null && now - e.seenAt < 20 && e.anchor.distanceToSqr(e.lastSeen) < 6 * 6;
        // Reinforcements add one unit each to force only. Health, casualty thresholds and
        // role-based planning remain those of the AI roster, not fictional extra riflemen.
        int extra = e.humans.size();
        if (extra > 0) own = new Own(own.alive() + extra, own.losses(), own.critical(), own.meanHealth(),
                own.minHealth(), own.power() + extra, own.captainAlive());
        return new Review(snapshot, own, breach, e.withdrawing());
    }

    /** Only the target player's presence or the locked roster's loaded headcount, never hostile HP. */
    private static Enemy enemyForce(ServerLevel level, Encounter e) {
        int alive = 0;
        int humans = 0;
        if (e.playerMode()) {
            var player = CombatTarget.player(level, e);
            if (player != null && player.level() == level && Perception.valid(player)) alive = 1;
        } else {
            Encounter enemy = SquadManager.get(level).squads.get(e.rival);
            if (e.hostile(enemy)) {
                e.beginForceEstimate(enemy.id, enemy.members.size()); // Rebuild after an ordinary save/load.
                for (var id : enemy.members.keySet()) if (SquadManager.loaded(level, enemy, id) != null) alive++;
                for (var id : enemy.humans) if (ArenaPlayers.loaded(level, id) != null) humans++;
            }
        }
        var ai = ForceBalancePolicy.estimate(e.enemyInitialSize, alive, e.inflictedDamage, e.playerMode());
        return humans == 0 ? ai : new Enemy(ai.alive() + humans, ai.power() + humans);
    }

    private static void traceForce(ServerLevel level, Encounter e, long now, Review review, Enemy enemy,
                                   Recommendation result) {
        if (!TacticalTrace.enabled() || (result.decision() == Decision.HOLD && now < e.nextForceTrace)) return;
        e.nextForceTrace = now + 100;
        Own own = review.own();
        TacticalTrace.log(level, e, e.members.get(e.captain), "FORCE_ASSESS", "ownPower", own.power(),
                "enemyPower", enemy.power(), "ratio", result.ratio(), "ownAlive", own.alive(), "enemyAlive", enemy.alive(),
                "critical", own.critical(), "meanHealth", own.meanHealth(), "losses", own.losses(),
                "decision", result.decision(), "reason", result.reason(), "breach", review.breach(),
                "lostSpecialist", e.lostSpecialist, "enemyInitialSize", e.enemyInitialSize, "inflictedDamage", e.inflictedDamage);
    }

    /** Strategic rotation never renews or cancels the withdrawal controller's own order. */
    static boolean rotate(Encounter e, long now, Snapshot snapshot) {
        if (e.withdrawing() || now < e.holdUntil || now < e.nextOrder) return false;
        var directive = StrategicAdvisor.advise(e.environment, e.profile, snapshot);
        directive = StrategicAdvisor.ensureSupportManeuver(directive, e.environment, snapshot);
        if (!directive.coordinated()) {
            if (directive.tempo() == StrategicAdvisor.Tempo.INDEPENDENT) {
                e.clearCommand();
                e.nextOrder = now + directive.cadenceTicks();
            }
            return false;
        }
        // Preserve the old open-ground counter-sniper response below pressure/search and safety.
        if (directive.tempo() == StrategicAdvisor.Tempo.OPEN_DOCTRINE && !snapshot.underFire() && !snapshot.searching()
                && e.reports != null && TacticAdvisor.advise(e.reports.primary(now)).denseSuppression()) {
            directive = new Directive(OrderType.SUPPRESS, directive.tempo(), directive.maneuverRoles(),
                    directive.baseOfFireRoles(), "weapon_advice", directive.cadenceTicks(), false, true);
        }
        e.orderIndex++;
        e.nextOrder = now + directive.cadenceTicks();
        e.command = new CommandState(directive.order(), now, now + 5, e.nextOrder + 5);
        e.directive = directive;
        return true;
    }

    /** True only on physical arrival, never on a timeout, path failure or lost tracking. */
    static boolean update(ServerLevel level, Encounter e, long now) {
        if (e.withdrawing()) {
            if (now >= e.withdrawUntil) return false;
            int index = 0;
            boolean arrived = true;
            for (var m : e.members.values()) {
                Pillager p = SquadManager.loaded(level, e, m.id);
                if (p == null) return false;
                if (p.position().distanceToSqr(e.rear) > 4 * 4) {
                    arrived = false;
                    if (WithdrawalPolicy.movementForLeg(index, e.leg) == MovementState.RUN) return false;
                }
                index++;
            }
            if (!arrived) {
                e.leg++;
                TacticalTrace.log(level, e, null, "WITHDRAW", "leg", e.leg, "rear", e.rear, "alive", e.members.size());
                for (var m : e.members.values()) m.nextMove = now + m.slot;
            }
            return arrived && disengaged(e, now);
        }
        if (!reviewDue(e, now)) return false;
        Pillager leader = SquadManager.loaded(level, e, e.captain);
        if (leader == null) return false;
        Vec3 contact = e.lastSeen != null ? e.lastSeen : e.clue;
        if (contact == null) return false;
        var review = review(e, now, leader.isAlive(), m -> {
            Pillager p = SquadManager.loaded(level, e, m.id);
            return p == null ? -1 : health(p);
        });
        if (review == null) return false;
        Snapshot snapshot = review.snapshot();
        int losses = review.own().losses();
        Enemy enemy = enemyForce(level, e);
        // Probe demand before paying for pathfinding. No order is issued until every route is checked.
        var potential = review.recommend(enemy, true);
        if (potential.decision() == Decision.WITHDRAW_TEAM
                && allowWithdrawal(potential.decision(), teamWithdrawalEnabled())) {
            if (e.proposedRear == null) {
                e.proposedRear = surface(level, e.anchor.add(away(e.anchor, contact).scale(14)));
                e.checkedRoutes = 0;
            }
            Vec3 rear = e.proposedRear;
            // At most one member path probe per tick; roster changes invalidate the proposal.
            var id = e.members.keySet().stream().skip(e.checkedRoutes).findFirst().orElse(null);
            Pillager mover = SquadManager.loaded(level, e, id);
            boolean safe = rear != null && Math.abs(rear.y - e.anchor.y) <= 4
                    && rear.distanceToSqr(contact) > e.anchor.distanceToSqr(contact)
                    && mover != null && reachable(level, mover, rear);
            if (safe && ++e.checkedRoutes < e.members.size()) return false;
            e.proposedRear = null;
            e.checkedRoutes = 0;
            var actual = review.recommend(enemy, safe);
            traceForce(level, e, now, review, enemy, actual);
            if (actual.decision() != Decision.WITHDRAW_TEAM) {
                var earlier = e.command;
                e.clearCommand();
                TacticalTrace.commandClear(level, e, earlier, "unsafe_rear");
                e.holdUntil = now + 60;
                TacticalTrace.log(level, e, null, "HOLD", "reason", "unsafe_rear", "until", e.holdUntil);
                for (var m : e.members.values()) m.nextMove = now;
                return false;
            }
            e.state = CombatState.WITHDRAWING;
            e.rear = rear;
            e.leg = 0;
            e.withdrawUntil = now + 320;
            var earlier = e.command;
            e.clearCommand();
            e.command = new CommandState(OrderType.WITHDRAW_TEAM, now, now, e.withdrawUntil);
            traceOrder(level, e, earlier, actual.reason(), losses, snapshot);
            TacticalTrace.log(level, e, null, "RETREAT_TEAM", "rear", rear, "breach", review.breach(),
                    "lostSpecialist", e.lostSpecialist, "reason", actual.reason());
            for (var m : e.members.values()) m.nextMove = now + m.slot;
            if (e.playerMode()) SquadManager.notifyParticipants(level, e, "敌方队长下令交替掩护后撤。");
            return false;
        }
        traceForce(level, e, now, review, enemy, potential);
        e.proposedRear = null;
        e.checkedRoutes = 0;
        var earlier = e.command;
        if (!rotate(e, now, snapshot)) {
            TacticalTrace.commandClear(level, e, earlier, "independent");
            return false;
        }
        OrderType order = e.command.type();
        e.scoutPoint = order == OrderType.SCOUT ? scoutPoint(level, e, contact, now) : null;
        traceOrder(level, e, earlier, e.directive.reason(), losses, snapshot);
        if (order == OrderType.SCOUT) TacticalTrace.log(level, e, null, "SCOUT", "goal", e.scoutPoint);
        return false;
    }

    private static void traceOrder(ServerLevel level, Encounter e, CommandState earlier, String reason, int losses,
                                   Snapshot snapshot) {
        CommandState command = e.command;
        Directive directive = e.directive;
        TacticalTrace.log(level, e, e.members.get(e.captain), "ORDER", "order", command.type(),
                "earlier", earlier == null ? null : earlier.type(), "issuedTick", command.issuedTick(),
                "deliveryTick", command.deliveryTick(), "expiresTick", command.expiresTick(), "reason", reason,
                "alive", e.members.size(), "losses", losses, "critical", snapshot.critical(), "seenAt", e.seenAt,
                "threatUntil", e.threatUntil, "targetKind", e.targetKind, "environment", e.environment.kind(),
                "tempo", directive == null ? StrategicAdvisor.Tempo.DEFENSIVE : directive.tempo(),
                "cadenceTicks", command.expiresTick() - command.deliveryTick(), "advance", directive != null && directive.advance(),
                "coordinated", directive == null || directive.coordinated(),
                "maneuverRoles", directive == null ? Set.of() : directive.maneuverRoles(),
                "baseOfFireRoles", directive == null ? Set.of() : directive.baseOfFireRoles(),
                "ticksSinceSeen", snapshot.ticksSinceSeen(), "ticksSinceHit", snapshot.ticksSinceHit(),
                "meanHealth", snapshot.meanHealth(), "minHealth", snapshot.minHealth(), "searching", snapshot.searching());
    }

    /** Legacy open-ground rotation, retained for comparison with the advisor. */
    static OrderType doctrineOrder(DoctrineProfile profile, int index) {
        int phase = Math.floorMod(index, 3);
        if (profile.aggression() >= .75) return phase == 1 ? OrderType.SUPPRESS : OrderType.FLANK;
        if (profile.suppressionBias() >= .8) return phase == 2 ? OrderType.OVERWATCH : OrderType.SUPPRESS;
        if (profile.reconBias() >= .75) return phase == 1 ? OrderType.SUPPRESS : OrderType.OVERWATCH;
        return switch (phase) {
            case 0 -> OrderType.SUPPRESS;
            case 1 -> OrderType.FLANK;
            default -> OrderType.OVERWATCH;
        };
    }

    static boolean disengaged(Encounter e, long now) {
        if (!e.withdrawing() || e.rear == null || e.paused() || now >= e.withdrawUntil || e.unloadPending) return false;
        return e.lastSeen == null || now - e.seenAt >= 20 || e.lastSeen.distanceToSqr(e.rear) > 12 * 12;
    }

    static boolean reachable(ServerLevel level, Pillager mob, Vec3 goal) {
        if (!Perception.loadedBetween(level, mob.position(), goal)) return false;
        var path = mob.getNavigation().createPath(BlockPos.containing(goal), 2);
        return path != null && path.canReach();
    }

    static double health(Pillager mob) {
        return Math.clamp((double) mob.getHealth() / Math.max(1, mob.getMaxHealth()), 0, 1);
    }

    static Vec3 away(Vec3 from, Vec3 target) {
        Vec3 diff = from.subtract(target);
        return diff.horizontalDistanceSqr() < 0.001 ? new Vec3(1, 0, 0) : new Vec3(diff.x, 0, diff.z).normalize();
    }

    static Vec3 surface(ServerLevel level, Vec3 point) {
        BlockPos column = BlockPos.containing(point);
        if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) return null;
        BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        if (!level.isPositionEntityTicking(feet) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !level.getFluidState(feet).isEmpty() || !level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) return null;
        return Vec3.atBottomCenterOf(feet);
    }

    static TerrainMap.Kind scoutTerrain(ServerLevel level, TerrainMap map, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return TerrainMap.Kind.BLOCKED;
        int x = pos.getX(), z = pos.getZ();
        if (map != null && map.inside(x - map.originX(), z - map.originZ())) {
            return map.kind(x - map.originX(), z - map.originZ());
        }
        // One centre and eight immediate neighbours, not the full tactical survey or a chunk request.
        var cell = TerrainSurvey.classify(level, x, z);
        if (cell.kind() != TerrainMap.Kind.GROUND) return cell.kind();
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            if (dx == 0 && dz == 0) continue;
            var neighbour = TerrainSurvey.classify(level, x + dx, z + dz);
            if (neighbour.kind().walkable && Math.abs(neighbour.height() - cell.height()) >= 2) return TerrainMap.Kind.CLIFF;
        }
        return TerrainMap.Kind.GROUND;
    }

    /** Small, bounded reconstruction around a stale report. No hidden target read. */
    private static Vec3 scoutPoint(ServerLevel level, Encounter e, Vec3 source, long now) {
        long observed = Math.clamp(e.seenAt, 0L, now);
        long initial = Math.max(observed, now - 60);
        BeliefField field = new BeliefField(5, 5, initial);
        TerrainMap map = e.arena ? SquadManager.get(level).arena.terrain() : null;
        var positions = new ArrayList<Vec3>(e.members.size());
        for (var m : e.members.values()) {
            Pillager p = SquadManager.loaded(level, e, m.id);
            if (p != null) positions.add(p.position());
        }
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            Vec3 point = source.add((x - 2) * 4, 0, (z - 2) * 4);
            BlockPos pos = BlockPos.containing(point);
            field.setTerrain(x, z, scoutTerrain(level, map, pos));
            if (x == 2 && z == 2) field.setCoverage(x, z, 1);
            else for (Vec3 position : positions) {
                if (position.distanceToSqr(point) < 6 * 6) {
                    field.setCoverage(x, z, 0.9);
                    break;
                }
            }
        }
        double ageFactor = Math.pow(BeliefField.RETENTION, (double) (initial - observed) / BeliefField.STEP_TICKS);
        field.observe(2, 2, (e.lastSeen == null ? 0.5 : 0.95) * ageFactor, initial);
        field.advance(now, 150);
        return field.scoutCandidate().map(c -> source.add((c.x() - 2) * 4, 0, (c.z() - 2) * 4)).orElse(source);
    }
}
