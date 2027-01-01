package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** A short, exact vanilla route. A nomination or successful moveTo is never an arrival. */
record CheckedWalk(BlockPos goal, Path path, Vec3 start, long expires) {
    static Foot foot(BlockPos b) { return new Foot(b.getX(), b.getY(), b.getZ()); }

    static BlockPos ground(ServerLevel level, Encounter e, int x, int z) {
        if (e.arena) {
            var map = SquadManager.get(level).arena.terrain();
            if (map == null || !map.ground(x - map.originX(), z - map.originZ())) return null;
            return new BlockPos(x, map.height(x - map.originX(), z - map.originZ()), z);
        }
        if (!level.hasChunkAt(new BlockPos(x, 0, z))) return null;
        return new BlockPos(x, TerrainSurvey.classify(level, x, z).height(), z);
    }

    static boolean safe(ServerLevel level, Encounter e, Pillager p, CoverField field, BlockPos b, long now, double min) {
        if (b == null || !FieldReload.safe(level, e, p, field, b, now)) return false;
        for (var t : e.cover.threats) if (CoverCoordinator.range(foot(b), t) < min) return false;
        return true;
    }

    static CheckedWalk find(ServerLevel level, Encounter e, Pillager p, CoverField field, BlockPos goal,
                            long now, double min, double limit) {
        if (p.blockPosition().equals(goal) || !safe(level, e, p, field, goal, now, min)) return null;
        var path = p.getNavigation().createPath(goal, 0);
        if (path == null || path.isDone() || !path.canReach() || path.getEndNode() == null
                || !path.getEndNode().asBlockPos().equals(goal)) return null;
        var walk = new CheckedWalk(goal, path, p.position(), now + (long) (limit * 8 + 12));
        return walk.valid(level, e, p, field, now, min, limit) ? walk : null;
    }

    boolean valid(ServerLevel level, Encounter e, Pillager p, CoverField field, long now, double min, double limit) {
        if (now >= expires || path.isDone() || !path.canReach() || path.getEndNode() == null
                || !goal.equals(path.getEndNode().asBlockPos()) || !HazardSensor.cool(level, p.blockPosition())) return false;
        return validSteps(p.blockPosition(), goal, path.getNextNodeIndex(), path.getNodeCount(), path::getNodePos,
                b -> safe(level, e, p, field, b, now, min), limit);
    }

    static boolean validSteps(BlockPos prev, BlockPos goal, int first, int count,
                              java.util.function.IntFunction<BlockPos> node,
                              java.util.function.Predicate<BlockPos> safe, double limit) {
        double length = 0;
        for (int i = first; i < count; i++) {
            var next = node.apply(i);
            if (next.equals(prev)) continue;
            int dx = next.getX() - prev.getX(), dz = next.getZ() - prev.getZ();
            if (Math.abs(dx) > 1 || Math.abs(dz) > 1 || Math.abs(next.getY() - prev.getY()) > 1
                    || !safe.test(next)) return false;
            if (dx != 0 && dz != 0 && (!safe.test(prev.offset(dx, 0, 0))
                    || !safe.test(prev.offset(0, 0, dz)))) return false;
            length += Math.sqrt(prev.distSqr(next));
            if (length > limit) return false;
            prev = next;
        }
        return prev.equals(goal);
    }

    boolean begin(Encounter.Member m, Pillager p) {
        GunnerBrain.stop(m, p);
        TeamPhaseDirector.lower(m, p);
        return p.getNavigation().moveTo(path, MovementState.WALK.speedMultiplier()) && owns(p);
    }

    boolean owns(Pillager p) { return p.getNavigation().getPath() == path; }
    static final double ARRIVAL_RADIUS = .6;
    boolean arrived(Pillager p) {
        return p.onGround() && p.blockPosition().equals(goal)
                && p.position().distanceToSqr(Vec3.atBottomCenterOf(goal)) <= ARRIVAL_RADIUS * ARRIVAL_RADIUS;
    }
    void stop(Encounter.Member m, Pillager p) { if (owns(p)) GunnerBrain.stop(m, p); }
}
