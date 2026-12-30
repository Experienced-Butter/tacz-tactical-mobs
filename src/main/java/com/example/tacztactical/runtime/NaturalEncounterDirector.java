package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.DoctrineSelection;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.doctrine.TerrainDoctrine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Map;
import java.util.Random;
import java.util.StringJoiner;

/** No per-player timers or rolls. A rejected placement consumes its interval, not any slots. */
final class NaturalEncounterDirector {
    private NaturalEncounterDirector() {}

    static final class Clock {
        private long previous = -1;

        boolean due(long now, int interval) {
            if (previous < 0 || now < previous) previous = now;
            if (now - previous < interval) return false;
            previous = now;
            return true;
        }
    }

    static void tick(ServerLevel level, SquadManager manager, long now, int budget) {
        if (level.dimension() != Level.OVERWORLD || !TacticalConfig.SPEC.isLoaded()
                || !TacticalConfig.ENABLE_TACTICAL_AI.get() || !TacticalConfig.ENABLE_NATURAL_SPAWNING.get()
                || !manager.naturalClock.due(now, TacticalConfig.NATURAL_SPAWN_INTERVAL_TICKS.get())
                || manager.arena.active() || level.getDifficulty() == Difficulty.PEACEFUL) return;
        int available = budget - manager.count();
        if (available < SquadPlanner.DEFAULT_SIZES.get(1)) return;
        var players = level.players().stream().filter(Perception::valid).toList();
        if (players.isEmpty() || level.random.nextDouble() >= TacticalConfig.NATURAL_SPAWN_CHANCE.get()) return;
        ServerPlayer player = players.get(level.random.nextInt(players.size()));
        Vec3 origin = player.position();
        Vec3 ground = SquadDeployment.safeSpot(level, origin);
        if (ground == null || Math.abs(ground.y - origin.y) > 2 || nearby(level, manager, player)) return;
        int tier = (int) players.stream().filter(p -> p.distanceToSqr(origin) <= 48 * 48)
                .limit(SquadPlanner.MAX_PLAYER_TIER).count();
        int size = SquadPlanner.DEFAULT_SIZES.get(tier);
        if (size > available) return;
        // MC RandomSource does not implement java.util.random.RandomGenerator.
        var random = new Random(level.random.nextLong());
        var baseWeights = TacticalConfig.naturalWeights();
        if (baseWeights.size() == TacticalDoctrine.values().length
                && baseWeights.values().stream().noneMatch(w -> Double.isFinite(w) && w > 0)) return;
        var positions = SquadDeployment.formation(level, origin, size, player.getLookAngle());
        if (positions.isEmpty()) return;
        int lanes = 0;
        boolean longSight = false;
        boolean lanesKnown = true;
        for (Vec3 pos : positions) {
            if (SquadDeployment.clearLane(level, pos, ground)) {
                lanes++;
                if (pos.distanceToSqr(ground) >= 28 * 28) longSight = true;
            } else if (!Perception.loadedBetween(level, pos, ground)) lanesKnown = false;
        }
        int clearRays = lanesKnown ? localSight(level, ground) : -1;
        var kind = TerrainDoctrine.assess(clearRays, lanes, size, longSight);
        var adjustedWeights = kind.map(k -> TerrainDoctrine.adjustedWeights(baseWeights, k)).orElse(baseWeights);
        var doctrine = DoctrineSelection.choose(EnumSet.allOf(TacticalDoctrine.class), adjustedWeights, random).orElse(null);
        if (doctrine == null) return;
        String site = kind.map(Enum::name).orElse("UNKNOWN");
        TacticalTrace.log(level, null, null, "DOCTRINE_SELECT", "doctrine", doctrine.id(), "tier", tier, "size", size,
                "terrain", site, "clearRays", clearRays, "lanes", lanes, "longSight", longSight,
                "baseWeights", summary(baseWeights), "adjustedWeights", summary(adjustedWeights));
        var terrain = new SquadPlanner.Terrain(lanes < size, longSight, lanes >= 2);
        var roles = DoctrinePlanner.plan(doctrine, tier, 0, terrain, random);
        var deployment = SquadDeployment.deploy(level, manager, roles, positions, doctrine, origin, null);
        if (deployment.squad() != null) TacticalTrace.log(level, deployment.squad(), null, "NATURAL_SPAWN",
                "roles", roles, "lanes", lanes, "longSight", longSight, "terrain", site);
    }

    /** A missing chunk is not cover. No tickets, terrain grid or extra random rolls. */
    private static int localSight(ServerLevel level, Vec3 ground) {
        int radius = 20;
        try {
            Vec3 min = ground.add(-radius, 0, -radius), max = ground.add(radius, 0, radius);
            if (!level.getWorldBorder().isWithinBounds(BlockPos.containing(min))
                    || !level.getWorldBorder().isWithinBounds(BlockPos.containing(max))
                    || !Perception.loadedBetween(level, min, max)) return -1;
            int clear = 0;
            for (int i = 0; i < TerrainDoctrine.LOCAL_RAYS; i++) {
                double angle = i * 2 * Math.PI / TerrainDoctrine.LOCAL_RAYS;
                Vec3 end = ground.add(radius * Math.cos(angle), 0, radius * Math.sin(angle));
                if (SquadDeployment.clearLane(level, ground, end)) clear++;
            }
            return clear;
        } catch (RuntimeException failure) {
            TacticalTrace.log(level, null, null, "TERRAIN_SAMPLE_FAILED", "error", failure.getClass().getSimpleName());
            return -1;
        }
    }

    private static String summary(Map<TacticalDoctrine, Double> weights) {
        var text = new StringJoiner(",");
        for (var doctrine : TacticalDoctrine.values()) text.add(doctrine.id() + ":" + weights.get(doctrine));
        return text.toString();
    }

    private static boolean nearby(ServerLevel level, SquadManager manager, ServerPlayer player) {
        for (Encounter e : manager.squads.values()) {
            if (player.distanceToSqr(e.anchor) <= 64 * 64 || player.getUUID().equals(e.target)) return true;
            for (var id : e.members.keySet()) {
                var mob = level.getEntity(id);
                if (mob != null && player.distanceToSqr(mob) <= 64 * 64) return true;
            }
        }
        return false;
    }
}
