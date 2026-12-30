package com.example.tacztactical.runtime;

import com.example.tacztactical.core.BeliefField;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.doctrine.DoctrineProfile;
import com.example.tacztactical.core.terrain.TerrainMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

final class SquadTactics {
    private SquadTactics() {}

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
        if (e.captain == null || now < e.holdUntil
                || (e.proposedRear == null && Math.floorMod(now + e.id.hashCode(), 10) != 0)) return false;
        Pillager leader = SquadManager.loaded(level, e, e.captain);
        if (leader == null) return false;
        Vec3 contact = e.lastSeen != null ? e.lastSeen : e.clue;
        if (contact == null) return false;
        int critical = 0;
        for (var m : e.members.values()) {
            Pillager p = SquadManager.loaded(level, e, m.id);
            if (p == null) return false;
            if (health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) critical++;
        }
        int losses = e.initialSize - e.members.size();
        boolean breach = (e.lastSeen != null && now - e.seenAt < 20 && e.anchor.distanceToSqr(e.lastSeen) < 6 * 6)
                || (e.lostSpecialist && losses >= 2);
        // Probe demand before paying for pathfinding. No order is issued until every route is checked.
        var potential = new WithdrawalPolicy.Situation(health(leader), e.initialSize, losses, critical,
                true, breach, false, true, false);
        if (WithdrawalPolicy.decide(potential) == WithdrawalPolicy.Decision.WITHDRAW) {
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
            var actual = new WithdrawalPolicy.Situation(health(leader), e.initialSize, losses, critical,
                    true, breach, false, safe, false);
            if (WithdrawalPolicy.decide(actual) != WithdrawalPolicy.Decision.WITHDRAW) {
                var earlier = e.command;
                e.command = null;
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
            issue(level, e, new CommandState(OrderType.WITHDRAW_TEAM, now, now, e.withdrawUntil),
                    breach ? "breach_or_specialist_loss" : critical >= WithdrawalPolicy.MIN_CRITICAL ? "critical_health" : "losses",
                    losses, critical);
            TacticalTrace.log(level, e, null, "RETREAT_TEAM", "rear", rear, "breach", breach, "lostSpecialist", e.lostSpecialist);
            for (var m : e.members.values()) m.nextMove = now + m.slot;
            if (e.playerMode()) SquadManager.notifyParticipants(level, e, "敌方队长下令交替掩护后撤。");
            return false;
        }
        e.proposedRear = null;
        e.checkedRoutes = 0;
        if (now < e.nextOrder) return false;
        boolean search = e.state == CombatState.SEARCH || e.lastSeen == null;
        OrderType order;
        String reason;
        if (now < e.threatUntil) {
            reason = "incoming_hits";
            order = OrderType.SUPPRESS;
        } else if (search) {
            reason = "lost_sight";
            order = OrderType.SCOUT;
            e.scoutPoint = scoutPoint(level, e, contact, now);
        } else if (TacticAdvisor.advise(e.reports.primary(now)).denseSuppression()) {
            reason = "weapon_advice";
            order = OrderType.SUPPRESS;
        } else {
            reason = "doctrine_rotation";
            order = doctrineOrder(e.profile, e.orderIndex++);
        }
        int cadence = e.profile.aggression() >= .75 ? 40 : e.profile.caution() >= .8 ? 70 : 60;
        e.nextOrder = now + cadence;
        issue(level, e, new CommandState(order, now, now + 5, e.nextOrder + 5), reason, losses, critical);
        if (order == OrderType.SCOUT) TacticalTrace.log(level, e, null, "SCOUT", "goal", e.scoutPoint);
        return false;
    }

    private static void issue(ServerLevel level, Encounter e, CommandState command, String reason, int losses, int critical) {
        var earlier = e.command;
        e.command = command;
        TacticalTrace.log(level, e, e.members.get(e.captain), "ORDER", "order", command.type(),
                "earlier", earlier == null ? null : earlier.type(), "issuedTick", command.issuedTick(),
                "deliveryTick", command.deliveryTick(), "expiresTick", command.expiresTick(), "reason", reason,
                "alive", e.members.size(), "losses", losses, "critical", critical, "seenAt", e.seenAt,
                "threatUntil", e.threatUntil, "targetKind", e.targetKind);
    }

    /** Threat response, weapon-specific advice and search take precedence over this rotation. */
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
