package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.hazard.EscapePlanner;
import com.example.tacztactical.core.hazard.Hazard;
import com.example.tacztactical.core.hazard.Hazard.Kind;
import com.example.tacztactical.core.hazard.Hazard.Point;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Per-member, transient. Never owns the gun, squad command, navigation path or world. */
final class HazardSensor {
    private static final int BLOCK_SCAN = 3;
    private static final double RUN = MovementState.RUN.speedMultiplier();
    private long nextScan;
    private long nextReport;
    private Kind danger;
    private Vec3 goal;

    static boolean liveCharge(boolean alive, int fuse) { return alive && fuse >= 0; }

    private static Point point(Vec3 v) { return new Point(v.x, v.y, v.z); }

    private static Kind hot(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.getFluidState().is(FluidTags.LAVA)) return Kind.LAVA;
        if (state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state)) return Kind.FIRE;
        return state.is(Blocks.MAGMA_BLOCK) ? Kind.MAGMA : null;
    }

    static boolean cool(ServerLevel level, BlockPos feet) {
        return level.hasChunkAt(feet) && level.getWorldBorder().isWithinBounds(feet)
                && hot(level, feet.below()) == null && hot(level, feet) == null && hot(level, feet.above()) == null;
    }

    private static List<Hazard> scan(ServerLevel level, Pillager p) {
        var found = new ArrayList<Hazard>();
        // Keep a second radius of charges as route constraints, not as triggers.
        var box = p.getBoundingBox().inflate(24, 16, 24);
        for (PrimedTnt t : level.getEntitiesOfClass(PrimedTnt.class, box)) {
            if (liveCharge(t.isAlive(), t.getFuse())) found.add(new Hazard(Kind.PRIMED_TNT, point(t.position()), t.getFuse()));
        }
        for (MinecartTNT t : level.getEntitiesOfClass(MinecartTNT.class, box)) {
            if (t.isPrimed() && liveCharge(t.isAlive(), t.getFuse())) {
                found.add(new Hazard(Kind.PRIMED_MINECART, point(t.position()), t.getFuse()));
            }
        }
        BlockPos feet = p.blockPosition();
        var cursor = new BlockPos.MutableBlockPos();
        for (int dx = -BLOCK_SCAN; dx <= BLOCK_SCAN; dx++) for (int dz = -BLOCK_SCAN; dz <= BLOCK_SCAN; dz++) {
            cursor.setWithOffset(feet, dx, 0, dz);
            if (!level.hasChunkAt(cursor)) continue;
            for (int dy = -1; dy <= 1; dy++) {
                cursor.setWithOffset(feet, dx, dy, dz);
                Kind kind = hot(level, cursor);
                if (kind != null) found.add(new Hazard(kind, point(Vec3.atCenterOf(cursor)), -1));
            }
        }
        return found;
    }

    /** True consumes the entire action tick, including between scans. No shooting or order changes. */
    boolean avoid(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (now < nextScan) return danger != null;
        nextScan = now + 3;
        var hazards = scan(level, p);
        Point here = point(p.position());
        Hazard main = EscapePlanner.primary(here, hazards).orElse(null);
        var nav = p.getNavigation();
        if (main == null) {
            if (danger != null) {
                TacticalTrace.log(level, e, m, "HAZARD_CLEAR", "type", danger, "pos", p.position(),
                        "order", e.command == null ? null : e.command.type());
                danger = null;
                goal = null;
                nav.stop();
                GunnerBrain.movement(m, p, MovementState.WALK);
                m.nextMove = now;
            }
            return false;
        }

        GunnerBrain.stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
        boolean changed = danger != main.kind();
        if (danger == null || changed && (main.kind().explosive || now >= nextReport)) {
            TacticalTrace.log(level, e, m, "HAZARD_DETECT", "type", main.kind(), "distance", here.distance(main.at()),
                    "fuse", main.fuse(), "pos", p.position(), "source", new Vec3(main.at().x(), main.at().y(), main.at().z()));
        }
        danger = main.kind();
        if (!changed && goal != null && !nav.isDone() && EscapePlanner.improves(here, point(goal), main, hazards)
                && safePath(level, p, nav.getPath(), here, hazards)) return true;

        nav.stop();
        Vec3 old = goal;
        double preferred = goal == null ? m.slot * Math.PI / 3 : Math.atan2(goal.z - p.getZ(), goal.x - p.getX());
        goal = route(level, p, here, hazards, main, preferred);
        GunnerBrain.movement(m, p, goal == null ? MovementState.WALK : MovementState.RUN);
        if (changed || old == null && goal != null || now >= nextReport && (goal == null || old.distanceToSqr(goal) >= 4)) {
            nextReport = now + 20;
            TacticalTrace.log(level, e, m, "HAZARD_AVOID", "type", danger, "distance", here.distance(main.at()),
                    "pos", p.position(), "goal", goal, "direction", goal == null ? null : goal.subtract(p.position()).normalize(),
                    "route", goal == null ? "blocked" : nav.isDone() ? "step" : "path", "mode", m.movement);
        }
        return true;
    }

    private static Vec3 route(ServerLevel level, Pillager p, Point here, List<Hazard> hazards, Hazard main, double preferred) {
        int probes = 0;
        for (Point option : EscapePlanner.candidates(here, hazards, main, preferred)) {
            Vec3 exit = SquadTactics.surface(level, new Vec3(option.x(), option.y(), option.z()));
            if (exit == null || Math.abs(exit.y - p.getY()) > 3 || !cool(level, BlockPos.containing(exit))
                    || !Perception.loadedBetween(level, p.position(), exit)
                    || !EscapePlanner.improves(here, point(exit), main, hazards)) continue;
            Path path = p.getNavigation().createPath(BlockPos.containing(exit), 0);
            if (safePath(level, p, path, here, hazards) && p.getNavigation().moveTo(path, RUN)) return exit;
            if (++probes >= 3) break;
        }
        // A cave, a bad heightmap or a hot starting node can defeat navigation. Try one clear,
        // supported cardinal step instead of issuing a blind move into a wall, pit or fire.
        Vec3 best = null;
        double angle = EscapePlanner.direction(here, hazards, preferred), bestDot = -2;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos feet = p.blockPosition().relative(dir);
            if (!cool(level, feet) || !level.isPositionEntityTicking(feet)
                    || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    || !level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                    || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) continue;
            Vec3 step = Vec3.atBottomCenterOf(feet);
            double dot = dir.getStepX() * Math.cos(angle) + dir.getStepZ() * Math.sin(angle);
            if (dot > bestDot && point(step).distance(main.at()) > here.distance(main.at())
                    && EscapePlanner.safeStep(here, point(step), hazards)) {
                best = step;
                bestDot = dot;
            }
        }
        if (best != null) p.getMoveControl().setWantedPosition(best.x, best.y, best.z, RUN);
        return best;
    }

    private static boolean safePath(ServerLevel level, Pillager p, Path path, Point here, List<Hazard> hazards) {
        if (path == null || !path.canReach() || path.isDone()) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            BlockPos node = path.getNodePos(i);
            if (node.equals(p.blockPosition())) continue; // May be starting in lava/fire.
            if (!level.isPositionEntityTicking(node) || !cool(level, node)
                    || !EscapePlanner.safeStep(here, point(Vec3.atBottomCenterOf(node)), hazards)) return false;
        }
        return true;
    }
}
