package com.example.tacztactical.config;

import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.arena.ArenaRules;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Map;

/** Read the values from the server scheduler after the world config has loaded. */
public final class TacticalConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLE_TACTICAL_AI;
    public static final ModConfigSpec.IntValue MAX_ACTIVE_GUNNERS;
    public static final ModConfigSpec.IntValue NETHER_WAIT_TICKS;
    public static final ModConfigSpec.BooleanValue ENABLE_NOTIFICATIONS;
    public static final ModConfigSpec.BooleanValue ENABLE_TACTICAL_TRACE;
    public static final ModConfigSpec.BooleanValue ENABLE_NATURAL_SPAWNING;
    public static final ModConfigSpec.IntValue NATURAL_SPAWN_INTERVAL_TICKS;
    public static final ModConfigSpec.DoubleValue NATURAL_SPAWN_CHANCE;
    public static final ModConfigSpec.BooleanValue ENABLE_MONSTER_SPAWN_SUPPRESSION;
    public static final ModConfigSpec.BooleanValue BLOCK_MONSTER_REINFORCEMENTS;
    public static final ModConfigSpec.IntValue MONSTER_SPAWN_SUPPRESSION_RADIUS;
    public static final ModConfigSpec.DoubleValue MONSTER_SPAWN_SUPPRESSION_CHANCE;
    public static final ModConfigSpec.DoubleValue DOCTRINE_LINE_INFANTRY_WEIGHT;
    public static final ModConfigSpec.DoubleValue DOCTRINE_ASSAULT_WEIGHT;
    public static final ModConfigSpec.DoubleValue DOCTRINE_FIRE_SUPPORT_WEIGHT;
    public static final ModConfigSpec.DoubleValue DOCTRINE_OVERWATCH_WEIGHT;
    public static final ModConfigSpec.IntValue ARENA_MAX_MATCH_TICKS;
    public static final ModConfigSpec.IntValue ARENA_COUNTDOWN_TICKS;
    public static final ModConfigSpec.BooleanValue ENABLE_TEAM_WITHDRAWAL;
    public static final ModConfigSpec.DoubleValue NEAR_MISS_PEEK_PENALTY_TICKS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ENABLE_TACTICAL_AI = builder.comment("Enable tactical AI for designated squad members.")
                .define("enableTacticalAI", true);
        MAX_ACTIVE_GUNNERS = builder.comment("Maximum regular gunners. The arena has a separate 2 x 7 budget.")
                .defineInRange("maxActiveGunners", 8, 1, 64);
        NETHER_WAIT_TICKS = builder.comment("Ticks to wait for a target to return from the Nether (20 ticks per second).")
                .defineInRange("netherWaitTicks", 200, 1, 72_000);
        ENABLE_NOTIFICATIONS = builder.comment("Send squad event notifications to encounter participants.")
                .define("enableNotifications", true);
        ENABLE_TACTICAL_TRACE = builder.comment("Append combat events to the world's tacztactical/tactical-trace.log (UTF-8).")
                .define("enableTacticalTrace", true);
        ENABLE_NATURAL_SPAWNING = builder.comment("Spawn patrols around eligible Overworld players. Commands are unaffected.")
                .define("enableNaturalSpawning", true);
        NATURAL_SPAWN_INTERVAL_TICKS = builder.defineInRange("naturalSpawnIntervalTicks", 1200, 100, 72_000);
        NATURAL_SPAWN_CHANCE = builder.comment("Chance per interval, once per world, not per player.")
                .defineInRange("naturalSpawnChance", 0.10, 0.0, 1.0);
        ENABLE_MONSTER_SPAWN_SUPPRESSION = builder.comment("Reduce only natural spawns of ordinary vanilla hostile mobs near living squad members. Independent of patrol spawning.")
                .define("enableMonsterSpawnSuppression", true);
        BLOCK_MONSTER_REINFORCEMENTS = builder.comment("Block hostile reinforcements within monsterSpawnSuppressionRadius of a living squad member, independently of natural spawn chance.")
                .define("blockMonsterReinforcements", true);
        MONSTER_SPAWN_SUPPRESSION_RADIUS = builder.comment("Three-dimensional suppression radius in blocks around each living squad member.")
                .defineInRange("monsterSpawnSuppressionRadius", 48, 1, 128);
        MONSTER_SPAWN_SUPPRESSION_CHANCE = builder.comment("Chance to reject a nearby natural monster spawn attempt, once regardless of overlapping squads. Default 1.0 rejects every eligible nearby attempt; reduce for partial suppression, or set 0.0 to disable suppression.")
                .defineInRange("monsterSpawnSuppressionChance", 1.0, 0.0, 1.0);
        DOCTRINE_LINE_INFANTRY_WEIGHT = builder.comment("Relative natural patrol weights. Zero disables that doctrine.")
                .defineInRange("doctrineLineInfantryWeight", 4.0, 0.0, 100.0);
        DOCTRINE_ASSAULT_WEIGHT = builder.defineInRange("doctrineAssaultWeight", 2.0, 0.0, 100.0);
        DOCTRINE_FIRE_SUPPORT_WEIGHT = builder.defineInRange("doctrineFireSupportWeight", 2.0, 0.0, 100.0);
        DOCTRINE_OVERWATCH_WEIGHT = builder.defineInRange("doctrineOverwatchWeight", 1.5, 0.0, 100.0);
        ARENA_MAX_MATCH_TICKS = builder.comment("Monster-only fighting limit, excluding the countdown (12000 ticks = 10 minutes at 20 TPS).",
                        "Any positive-combat-damage exchange with a player disables this deadline for that match; elimination/withdrawal still apply.")
                .defineInRange("arenaMaxMatchTicks", ArenaRules.DEFAULT_MONSTER_LIMIT_TICKS, 100, 72_000);
        ARENA_COUNTDOWN_TICKS = builder.defineInRange("arenaCountdownTicks", 30, 1, 1200);
        ENABLE_TEAM_WITHDRAWAL = builder.comment(
                        "Allow a squad to abandon combat with WITHDRAW_TEAM. Disable on test servers so fights resolve by combat rather than early retreat; individual wounded withdrawal is separate.")
                .define("enableTeamWithdrawal", true);
        NEAR_MISS_PEEK_PENALTY_TICKS = builder.comment(
                        "Extra hesitation ticks applied to a squad member's next cover peek per accumulated near-miss bullet.",
                        "Several bullets add pressure; pressure decays each tick. Set 0 to disable near-miss influence.")
                .defineInRange("nearMissPeekPenaltyTicks", 12.0, 0.0, 60.0);
        SPEC = builder.build();
    }

    public static Map<TacticalDoctrine, Double> naturalWeights() {
        if (!SPEC.isLoaded()) return Map.of();
        return Map.of(TacticalDoctrine.LINE_INFANTRY, DOCTRINE_LINE_INFANTRY_WEIGHT.get(),
                TacticalDoctrine.ASSAULT, DOCTRINE_ASSAULT_WEIGHT.get(),
                TacticalDoctrine.FIRE_SUPPORT, DOCTRINE_FIRE_SUPPORT_WEIGHT.get(),
                TacticalDoctrine.OVERWATCH, DOCTRINE_OVERWATCH_WEIGHT.get());
    }

    public static double nearMissPeekPenaltyTicks() {
        return SPEC.isLoaded() ? NEAR_MISS_PEEK_PENALTY_TICKS.get() : 12.0;
    }

    private TacticalConfig() {}
}
