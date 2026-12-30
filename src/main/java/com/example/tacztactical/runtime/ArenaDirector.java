package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.arena.ArenaOutcome;
import com.example.tacztactical.core.arena.ArenaRules;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentTactics;
import com.example.tacztactical.core.strategy.TacticalRoster;
import com.example.tacztactical.core.terrain.BattlefieldPlanner;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** One transient match per overworld manager; no entity or level references survive a tick. */
final class ArenaDirector {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TicketType<UUID> TICKET = TicketType.create("tacztactical_arena", UUID::compareTo);
    // A survey may reach three chunks from the command chunk. Entity ticking needs two more levels.
    private static final int RADIUS = (TerrainSurvey.ARENA_RADIUS + 15) / 16 + 2;
    private record Match(Encounter red, Encounter blue, ChunkPos center, UUID ticket, TerrainMap terrain,
                         BattleEnvironment environment, long start) {}
    private record Strength(int alive, double health) {}
    private Match match;
    private boolean fighting;
    private final Set<UUID> playerCombatants = new HashSet<>();
    private String lastResult;
    final Set<UUID> projectiles = new HashSet<>();

    boolean active() { return match != null; }
    boolean fighting() { return fighting; }
    boolean playerInvolved() { return !playerCombatants.isEmpty(); }
    UUID redSquad() { return match == null ? null : match.red.id; }
    UUID blueSquad() { return match == null ? null : match.blue.id; }
    String lastResult() { return lastResult; }
    TerrainMap terrain() { return match == null ? null : match.terrain; }
    BattleEnvironment environment() { return match == null ? null : match.environment; }
    boolean terrainCovers(Vec3 pos) {
        TerrainMap map = terrain();
        return map != null && pos != null && map.inside((int) Math.floor(pos.x) - map.originX(),
                (int) Math.floor(pos.z) - map.originZ());
    }

    /** Null on success. Both sites are checked before committing either roster. */
    String start(ServerLevel level, SquadManager manager, Vec3 center, TacticalDoctrine redDoctrine,
                 TacticalDoctrine blueDoctrine, int players, int requested) {
        if (active()) return "已有竞技场对局，请先使用 arena stop。";
        if (level.dimension() != Level.OVERWORLD || level.getDifficulty() == Difficulty.PEACEFUL
                || SquadManager.limit() == 0) return "竞技场需要非和平主世界，并启用战术 AI。";
        var random = new Random(level.random.nextLong());
        var redTemplate = SquadDeployment.roles(redDoctrine, players, requested, null, random);
        var blueTemplate = SquadDeployment.roles(blueDoctrine, players, requested, null, random);
        if (redTemplate.isEmpty() || redTemplate.size() != blueTemplate.size()) return "竞技场需要两支人数相同的非空队伍。";
        BlockPos origin = BlockPos.containing(center);
        ChunkPos chunk = new ChunkPos(origin);
        UUID ticket = UUID.randomUUID();
        Encounter red = null, blue = null;
        level.getChunkSource().addRegionTicket(TICKET, chunk, RADIUS, ticket);
        try {
            // Registering a ticket alone does not synchronously make the heightmaps available.
            int r = TerrainSurvey.ARENA_RADIUS;
            for (int cz = (origin.getZ() - r) >> 4; cz <= (origin.getZ() + r) >> 4; cz++) {
                for (int cx = (origin.getX() - r) >> 4; cx <= (origin.getX() + r) >> 4; cx++) {
                    level.getChunk(cx, cz);
                }
            }
            TerrainMap map = TerrainSurvey.sample(level, center, r);
            BitSet excluded = playerExclusions(level, map);
            var site = BattlefieldPlanner.plan(map, redTemplate.size(), excluded).orElse(null);
            archive(level, map, excluded.cardinality());
            if (site == null) return "附近没有可供双方部署的连通安全阵地。请换到有树干、缓坡或小山脊等自然掩体的地表，远离岩浆、陡崖和玩家。";
            var environment = BattleEnvironment.assess(map, site);
            var redRoles = TacticalRoster.adaptForLargeBattle(redTemplate, environment);
            var blueRoles = TacticalRoster.adaptForLargeBattle(blueTemplate, environment);
            List<Vec3> redPositions = positions(map, site.red()), bluePositions = positions(map, site.blue());
            if (redRoles.size() != redPositions.size() || blueRoles.size() != bluePositions.size())
                return "环境编制与部署点数量不匹配。";
            var first = SquadDeployment.deploy(level, manager, redRoles, redPositions, redDoctrine,
                    bluePositions.getFirst(), ChatFormatting.RED);
            red = first.squad();
            if (red == null) return first.error();
            var second = SquadDeployment.deploy(level, manager, blueRoles, bluePositions, blueDoctrine,
                    redPositions.getFirst(), ChatFormatting.BLUE);
            blue = second.squad();
            if (blue == null) return second.error();
            red.rival = blue.id;
            blue.rival = red.id;
            red.beginForceEstimate(blue.id, blueRoles.size());
            blue.beginForceEstimate(red.id, redRoles.size());
            red.environment = blue.environment = environment;
            long start = level.getGameTime() + TacticalConfig.ARENA_COUNTDOWN_TICKS.get();
            TacticalTrace.log(level, null, null, "TERRAIN_PLAN", "redId", red.code(), "blueId", blue.code(),
                    "red", redPositions, "blue", bluePositions, "score", site.score(), "separation", site.separation(),
                    "coverRed", site.coverRed(), "coverBlue", site.coverBlue(), "blockedOnAxis", site.blockedOnAxis(),
                    "ridgeOnAxis", site.ridgeOnAxis(), "waterOnAxis", site.waterOnAxis(),
                    "elevationDifference", site.elevationDifference(), "heightRangeRed", site.heightRangeRed(),
                    "heightRangeBlue", site.heightRangeBlue(), "environment", environment.kind(),
                    "summary", environment.summary(), "cqbWeight", EnvironmentTactics.cqbWeight(environment));
            TacticalTrace.log(level, null, null, "STRATEGY_ROSTER", "environment", environment.kind(),
                    "redId", red.code(), "redTemplate", redTemplate, "redRoles", redRoles,
                    "blueId", blue.code(), "blueTemplate", blueTemplate, "blueRoles", blueRoles);
            TacticalTrace.log(level, null, null, "ARENA_START", "center", center,
                    "redId", red.code(), "redFaction", red.faction, "redDoctrine", redDoctrine.id(), "redRoles", redRoles,
                    "blueId", blue.code(), "blueFaction", blue.faction, "blueDoctrine", blueDoctrine.id(), "blueRoles", blueRoles);
            TacticalTrace.log(level, null, null, "ARENA_COUNTDOWN_START", "redId", red.code(), "blueId", blue.code(), "fightAt", start);
            match = new Match(red, blue, chunk, ticket, map, environment, start);
            return null;
        } finally {
            if (match == null) {
                try {
                    retireBoth(level, manager, red, blue);
                } finally {
                    level.getChunkSource().removeRegionTicket(TICKET, chunk, RADIUS, ticket);
                }
            }
        }
    }

    private static void retireBoth(ServerLevel level, SquadManager manager, Encounter red, Encounter blue) {
        try {
            if (red != null) manager.retire(level, red);
        } finally {
            if (blue != null) manager.retire(level, blue);
        }
    }

    private static List<Vec3> positions(TerrainMap map, List<BattlefieldPlanner.Position> cells) {
        return cells.stream().map(p -> new Vec3(map.originX() + p.x() + 0.5, p.height(),
                map.originZ() + p.z() + 0.5)).toList();
    }

    private static BitSet playerExclusions(ServerLevel level, TerrainMap map) {
        var excluded = new BitSet(map.cellCount());
        for (var player : level.players()) {
            int px = player.getBlockX() - map.originX(), pz = player.getBlockZ() - map.originZ();
            for (int z = Math.max(0, pz - 10); z <= Math.min(map.depth() - 1, pz + 10); z++) {
                for (int x = Math.max(0, px - 10); x <= Math.min(map.width() - 1, px + 10); x++) {
                    if (player.distanceToSqr(map.originX() + x + 0.5, map.height(x, z), map.originZ() + z + 0.5) < 100)
                        excluded.set(map.index(x, z));
                }
            }
        }
        return excluded;
    }

    private static void archive(ServerLevel level, TerrainMap map, int excluded) {
        if (!TacticalTrace.enabled()) return;
        var stats = map.summary();
        TacticalTrace.log(level, null, null, "TERRAIN_SURVEY", "originX", map.originX(), "originZ", map.originZ(),
                "width", map.width(), "depth", map.depth(), "ground", stats.ground(), "water", stats.water(),
                "hazard", stats.hazard(), "cliff", stats.cliff(), "blocked", stats.blocked(),
                "meanCover", stats.meanCover(), "excluded", excluded);
        try {
            var dir = Files.createDirectories(level.getServer().getWorldPath(LevelResource.ROOT).resolve("tacztactical"));
            Files.writeString(dir.resolve("last-terrain-map.txt"), map.ascii());
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Could not archive the arena terrain snapshot: {}", ex.toString());
        }
    }

    void tick(ServerLevel level, SquadManager manager, long now) {
        if (!active()) return;
        if (SquadManager.limit() == 0 || level.getDifficulty() == Difficulty.PEACEFUL) {
            stop(level, manager);
            return;
        }
        level.resetEmptyTime(); // A console-only match must keep ticking the entities, not just the clock.
        if (now < match.start) return;
        if (!fighting) {
            fighting = true;
            // Deployment is not contact. Encounter.engage starts each side's progress clock.
            TacticalTrace.log(level, null, null, "ARENA_FIGHT", "redId", match.red.code(), "blueId", match.blue.code(),
                    "maxTicks", TacticalConfig.ARENA_MAX_MATCH_TICKS.get());
            CombatTarget.refresh(level, match.red, now);
            CombatTarget.refresh(level, match.blue, now);
        }
        evaluate(level, manager, now);
    }

    /**
     * Latch only on positive combat damage exchanged with a roster during the fight.
     * Creative/spectator presence alone is not participation; active creative attacks still count.
     * No player name or UUID is written to the trace, and leaving the area does not restart the clock.
     */
    private void notePlayer(ServerLevel level, ServerPlayer player, UUID squadId, String evidence) {
        if (!fighting || match == null || player == null || player.level() != level || !player.isAlive()
                || player.isRemoved() || player.isSpectator() || squadId == null
                || !(squadId.equals(match.red.id) || squadId.equals(match.blue.id))) return;
        if (!playerCombatants.add(player.getUUID())) return;
        TacticalTrace.log(level, null, null, "ARENA_PLAYER_ENGAGED", "players", playerCombatants.size(),
                "deadline", "none", "evidence", evidence);
        LOGGER.info("Arena player involvement recorded ({} unique); match deadline disabled.", playerCombatants.size());
    }

    /** A connected player dealt positive, directly attributed damage (including their primed TNT). */
    void playerHitSquad(ServerLevel level, ServerPlayer player, UUID squadId) {
        notePlayer(level, player, squadId, "player_damage");
    }

    /** A match combatant, or its stamped projectile after death, dealt positive damage to a player. */
    void playerUnderFire(ServerLevel level, ServerPlayer player, UUID squadId) {
        notePlayer(level, player, squadId, "squad_damage");
    }

    void finishWithdrawal(ServerLevel level, SquadManager manager, long now) {
        // Both brains must have run before either squad's successful retreat can decide the match.
        if (fighting && (out(match.red) || out(match.blue))) evaluate(level, manager, now);
    }

    private static boolean out(Encounter e) {
        return e.withdrawn || e.state == CombatState.ENDED || e.state == CombatState.DEAD || e.members.isEmpty();
    }

    private static Strength strength(ServerLevel level, Encounter team) {
        int alive = 0;
        double health = 0;
        for (UUID id : team.members.keySet()) {
            if (level.getEntity(id) instanceof Pillager mob && mob.isAlive() && !mob.isRemoved()
                    && mob.getPersistentData().hasUUID(SquadManager.MARKER)
                    && team.id.equals(mob.getPersistentData().getUUID(SquadManager.MARKER))) {
                alive++;
                health += mob.getHealth();
            }
        }
        return new Strength(alive, health);
    }

    private ArenaRules.Snapshot snapshot(ServerLevel level, long now) {
        var red = strength(level, match.red);
        var blue = strength(level, match.blue);
        return new ArenaRules.Snapshot(red.alive, red.health, blue.alive, blue.health,
                out(match.red), out(match.blue), Math.max(0, now - match.start), TacticalConfig.ARENA_MAX_MATCH_TICKS.get(),
                playerInvolved());
    }

    private void evaluate(ServerLevel level, SquadManager manager, long now) {
        var snapshot = snapshot(level, now);
        ArenaOutcome outcome = ArenaRules.evaluate(snapshot);
        if (!ArenaRules.finished(outcome)) return;
        String fields = report(match.red, match.blue, snapshot, outcome);
        lastResult = "ARENA_RESULT " + fields;
        TacticalTrace.result(level, fields);
        LOGGER.info("{}", lastResult);
        stop(level, manager);
    }

    String status(ServerLevel level) {
        if (!active()) return "arena=idle";
        long now = level.getGameTime();
        return (fighting ? "arena=fighting " : "arena=countdown remaining=" + Math.max(0, match.start - now) + " ")
                + report(match.red, match.blue, snapshot(level, now), ArenaOutcome.ONGOING);
    }

    static String report(Encounter red, Encounter blue, ArenaRules.Snapshot s, ArenaOutcome outcome) {
        String report = String.format(Locale.ROOT, "redDoctrine=%s blueDoctrine=%s winner=%s ticks=%d redAlive=%d blueAlive=%d "
                        + "redHealth=%.2f blueHealth=%.2f redShots=%d blueShots=%d redHits=%d blueHits=%d "
                        + "redReloads=%d blueReloads=%d redWithdrawn=%s blueWithdrawn=%s redId=%s blueId=%s",
                red.doctrine.id(), blue.doctrine.id(), outcome, s.elapsedTicks(), s.redAlive(), s.blueAlive(),
                s.redHealth(), s.blueHealth(), red.shots(), blue.shots(), red.confirmedHits, blue.confirmedHits,
                red.reloads(), blue.reloads(), red.withdrawn, blue.withdrawn, red.code(), blue.code());
        return s.playerParticipating() ? report + " playerInvolved=true maxTicks=none" : report;
    }

    boolean stop(ServerLevel level, SquadManager manager) {
        if (!active()) return false;
        Match old = match;
        TacticalTrace.log(level, null, null, "ARENA_STOP", "redId", old.red.code(), "blueId", old.blue.code(),
                "fighting", fighting, "projectiles", projectiles.size());
        match = null;
        fighting = false;
        playerCombatants.clear();
        try {
            retireBoth(level, manager, old.red, old.blue);
            for (UUID id : Set.copyOf(projectiles)) {
                if (level.getEntity(id) instanceof Projectile p && p.getPersistentData().getBoolean(TacticalEvents.ARENA)) p.discard();
            }
        } finally {
            projectiles.clear();
            level.getChunkSource().removeRegionTicket(TICKET, old.center, RADIUS, old.ticket);
        }
        return true;
    }
}
