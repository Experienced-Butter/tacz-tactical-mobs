package com.example.tacztactical.runtime;

import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import com.example.tacztactical.core.terrain.TerrainSurface;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.BitSet;

/** Read-only, server-thread snapshot. Arena code owns tickets; ordinary scouts never load chunks. */
final class TerrainSurvey {
    /** 85x85 survey: enough room for two valid bases roughly fifty blocks apart without map-edge bias. */
    static final int ARENA_RADIUS = 42;
    private TerrainSurvey() {}

    private static boolean hot(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.SWEET_BERRY_BUSH) || CampfireBlock.isLitCampfire(state);
    }

    static TerrainMap sample(ServerLevel level, Vec3 center, int radius) {
        if (radius < 1 || radius > 63) throw new IllegalArgumentException("Invalid survey radius");
        int width = radius * 2 + 1;
        int originX = (int) Math.floor(center.x) - radius;
        int originZ = (int) Math.floor(center.z) - radius;
        Kind[] kinds = new Kind[width * width];
        int[] heights = new int[kinds.length];
        var obstacles = new BitSet(kinds.length);
        for (int z = 0; z < width; z++) for (int x = 0; x < width; x++) {
            int i = z * width + x;
            Cell cell = classify(level, originX + x, originZ + z);
            kinds[i] = cell.kind;
            heights[i] = cell.height;
            if (cell.hard) obstacles.set(i);
        }
        return TerrainSurface.build(width, width, originX, originZ, kinds, heights, obstacles);
    }

    record Cell(Kind kind, int height, boolean hard) {
        Cell(Kind kind, int height) { this(kind, height, false); }
    }

    /** Absolute Y of the feet or water surface, not the riverbed. Leaves are never a floor. */
    static Cell classify(ServerLevel level, int x, int z) {
        BlockPos column = new BlockPos(x, 0, z);
        if (!level.getWorldBorder().isWithinBounds(column) || !level.hasChunkAt(column)) {
            return new Cell(Kind.BLOCKED, 0);
        }
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos feet = new BlockPos(x, top, z), floorPos = feet.below(), head = feet.above();
        if (level.isOutsideBuildHeight(head) || level.isOutsideBuildHeight(floorPos)) return new Cell(Kind.BLOCKED, top);
        BlockState floor = level.getBlockState(floorPos);
        BlockState atFeet = level.getBlockState(feet), atHead = level.getBlockState(head);
        if (hot(floor) || hot(atFeet) || hot(atHead)) return new Cell(Kind.HAZARD, top);
        if (floor.is(BlockTags.LOGS) || floor.is(BlockTags.WALLS) || floor.is(BlockTags.FENCES)
                || floor.is(BlockTags.FENCE_GATES)) return new Cell(Kind.BLOCKED, top, true);
        if (floor.is(BlockTags.LEAVES) || !atFeet.getCollisionShape(level, feet).isEmpty()
                || !atHead.getCollisionShape(level, head).isEmpty() || !atFeet.getFluidState().isEmpty()
                || !atHead.getFluidState().isEmpty()) return new Cell(Kind.BLOCKED, top);
        var fluid = floor.getFluidState();
        if (!fluid.isEmpty()) {
            // Waterlogged solid blocks and unknown fluids are not an open wading surface.
            if (!fluid.is(FluidTags.WATER) || !floor.getCollisionShape(level, floorPos).isEmpty())
                return new Cell(Kind.BLOCKED, top);
            if (hot(level.getBlockState(floorPos.below()))) return new Cell(Kind.HAZARD, top);
            return new Cell(Kind.WATER, top);
        }
        if (!floor.isFaceSturdy(level, floorPos, Direction.UP)) return new Cell(Kind.BLOCKED, top);
        return new Cell(Kind.GROUND, top);
    }
}
