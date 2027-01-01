package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.arena.ArenaOpeningGate;
import com.example.tacztactical.core.arena.ArenaOutcome;
import com.example.tacztactical.core.arena.ArenaRules;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentTactics;
import com.example.tacztactical.core.terrain.BattlefieldPlanner;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
                         BattleEnvironment environment, ArenaOpeningGate opening, ArenaPlayers players,
                         String deploymentSummary) {}
    /** Target opening for controlled monster tests; narrower terrain degrades through two fallback tiers. */
    static final int ARENA_MIN_OPENING_BLOCKS = 48, ARENA_MAX_OPENING_BLOCKS = 54;
    static final double ARENA_PREFERRED_OPENING_BLOCKS = 50.0;
    private record Strength(int alive, double health) {}
    private Match match;
    private final Set<UUID> playerCombatants = new HashSet<>();
    private long cleanupAt = -1;
    private ArenaOutcome decidedOutcome;
    private boolean contactAnnounced;
    private String lastResult;
    final Set<UUID> projectiles = new HashSet<>();

    boolean active() { return match != null; }
    boolean fighting() {
        return active() && cleanupAt < 0 && match.opening.stage() == ArenaOpeningGate.Stage.OPEN;
    }
    boolean playerInvolved() { return !playerCombatants.isEmpty(); }

    Encounter playerTeam(UUID id) { return fighting() ? match.players.owner(id) : null; }

    String join(ServerLevel level, ServerPlayer player, ArenaPlayers.Side side) {
        if (!active()) return "当前没有进行中的竞技场对局。";
        if (!fighting()) return "仅可在开战后、结算前加入。";
        if (ArenaPlayers.loaded(level, player.getUUID()) != player || !terrainCovers(player.position()))
            return "请以存活的生存或冒险玩家身份进入主世界竞技场范围。";
        if (!match.players.join(match.ticket, player.getUUID(), side)) return "不能直接换队，请先使用 arena leave。";
        return null;
    }

    boolean leave(UUID id) { return active() && match.players.leave(id); }

    private void prunePlayers(ServerLevel level) {
        if (match.red.humans.isEmpty() && match.blue.humans.isEmpty()) return;
        match.players.retain(id -> {
            var p = ArenaPlayers.loaded(level, id);
            return p != null && terrainCovers(p.position());
        });
    }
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
        return start(level, manager, center, redDoctrine, blueDoctrine,
                random -> ArenaComposition.legacy(redDoctrine, blueDoctrine, players, requested, random));
    }

    String start(ServerLevel level, SquadManager manager, Vec3 center, TacticalDoctrine redDoctrine,
                 TacticalDoctrine blueDoctrine, java.util.function.Function<Random, ArenaComposition> request) {
        if (active()) return "已有竞技场对局，请先使用 arena stop。";
        if (level.dimension() != Level.OVERWORLD || level.getDifficulty() == Difficulty.PEACEFUL
                || SquadManager.limit() == 0) return "竞技场需要非和平主世界，并启用战术 AI。";
        ArenaComposition composition;
        try {
            composition = request.apply(new Random(level.random.nextLong()));
        } catch (IllegalArgumentException invalid) {
            return invalid.getMessage();
        }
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
            var wide = BattlefieldPlanner.plan(map, composition.size, excluded,
                    ARENA_MIN_OPENING_BLOCKS, ARENA_MAX_OPENING_BLOCKS, ARENA_PREFERRED_OPENING_BLOCKS);
            String openingRange = wide.isPresent() ? "target_48_54" : "fallback";
            var site = wide.or(() -> BattlefieldPlanner.plan(map, composition.size, excluded,
                    24, 40, 32.0)).or(() -> BattlefieldPlanner.plan(map, composition.size, excluded)).orElse(null);
            if (site != null && "fallback".equals(openingRange))
                openingRange = site.separation() >= 24 ? "fallback_24_40" : "fallback_14_30";
            archive(level, map, excluded.cardinality());
            if (site == null) return "附近没有可供双方生成的安全地表位置。请换到有树干、缓坡或小山脊等自然掩体的地表，远离岩浆、陡崖和玩家。";
            var environment = BattleEnvironment.assess(map, site);
            var plan = composition.resolve(environment);
            var redRoles = plan.roles().red();
            var blueRoles = plan.roles().blue();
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
            red.beginForceEstimate(blue.id, blue.initialSize);
            blue.beginForceEstimate(red.id, red.initialSize);
            red.environment = blue.environment = environment;
            long start = level.getGameTime() + TacticalConfig.ARENA_COUNTDOWN_TICKS.get();
            TacticalTrace.log(level, null, null, "TERRAIN_PLAN", "redId", red.code(), "blueId", blue.code(),
                    "red", redPositions, "blue", bluePositions, "score", site.score(), "separation", site.separation(),
                    "coverRed", site.coverRed(), "coverBlue", site.coverBlue(), "blockedOnAxis", site.blockedOnAxis(),
                    "ridgeOnAxis", site.ridgeOnAxis(), "waterOnAxis", site.waterOnAxis(),
                    "elevationDifference", site.elevationDifference(), "heightRangeRed", site.heightRangeRed(),
                    "heightRangeBlue", site.heightRangeBlue(), "environment", environment.kind(),
                    "openingRange", openingRange, "preferredOpening", ARENA_PREFERRED_OPENING_BLOCKS,
                    "summary", environment.summary(), "cqbWeight", EnvironmentTactics.cqbWeight(environment));
            TacticalTrace.log(level, null, null, "STRATEGY_ROSTER", "environment", environment.kind(),
                    "composition", composition.mode, "teamSize", composition.size, "warning", plan.warning(),
                    "redId", red.code(), "redTemplate", plan.templates().red(), "redRoles", redRoles,
                    "blueId", blue.code(), "blueTemplate", plan.templates().blue(), "blueRoles", blueRoles);
            TacticalTrace.log(level, null, null, "ARENA_START", "center", center,
                    "composition", composition.mode, "teamSize", composition.size,
                    "redId", red.code(), "redFaction", red.faction, "redDoctrine", redDoctrine.id(), "redRoles", redRoles,
                    "blueId", blue.code(), "blueFaction", blue.faction, "blueDoctrine", blueDoctrine.id(), "blueRoles", blueRoles);
            TacticalTrace.log(level, null, null, "ARENA_COUNTDOWN_START", "redId", red.code(), "blueId", blue.code(), "fightAt", start);
            if (TacticalTrace.enabled()) {
                traceOpening(level, red, blue, "DEPLOYED", start,
                        openingRoster(level, manager, red), openingRoster(level, manager, blue));
            }
            String summary = " composition=" + composition.mode + " teamSize=" + composition.size
                    + " redRoster=" + ArenaComposition.summary(redRoles) + " blueRoster=" + ArenaComposition.summary(blueRoles)
                    + (plan.warning().isEmpty() ? "" : " " + plan.warning());
            match = new Match(red, blue, chunk, ticket, map, environment, new ArenaOpeningGate(start),
                    new ArenaPlayers(ticket, red, blue), summary);
            cleanupAt = -1;
            decidedOutcome = null;
            contactAnnounced = false;
            announceSpawn(level, red, blue, redRoles.size(), blueRoles.size());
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

    private static ArenaOpeningGate.Roster openingRoster(ServerLevel level, SquadManager manager, Encounter team) {
        int missing = 0, invalid = 0, notTicking = 0;
        for (UUID id : team.members.keySet()) {
            var entity = level.getEntity(id);
            if (entity == null) missing++;
            else if (!(entity instanceof Pillager mob) || !mob.isAlive() || mob.isRemoved()
                    || manager.owner(mob) != team) invalid++;
            else if (!level.isPositionEntityTicking(mob.blockPosition())) notTicking++;
        }
        return new ArenaOpeningGate.Roster(team.initialSize, team.members.size(), missing, invalid, notTicking,
                manager.squads.get(team.id) == team && !out(team));
    }

    private static void traceOpening(ServerLevel level, Encounter red, Encounter blue, String stage, long scheduledAt,
                                     ArenaOpeningGate.Roster r, ArenaOpeningGate.Roster b) {
        TacticalTrace.log(level, null, null, "ARENA_OPENING", "stage", stage, "fightAt", scheduledAt,
                "redId", red.code(), "redExpected", r.expected(), "redEnrolled", r.enrolled(), "redActive", r.active(),
                "redMissing", r.missing(), "redInvalid", r.invalid(), "redNotTicking", r.notTicking(),
                "redAnchorTicking", level.isPositionEntityTicking(BlockPos.containing(red.anchor)),
                "blueId", blue.code(), "blueExpected", b.expected(), "blueEnrolled", b.enrolled(), "blueActive", b.active(),
                "blueMissing", b.missing(), "blueInvalid", b.invalid(), "blueNotTicking", b.notTicking(),
                "blueAnchorTicking", level.isPositionEntityTicking(BlockPos.containing(blue.anchor)));
    }

    private boolean openIfReady(ServerLevel level, SquadManager manager, long now) {
        var opening = match.opening;
        if (now < opening.scheduledAt()) return false;
        var red = openingRoster(level, manager, match.red);
        var blue = openingRoster(level, manager, match.blue);
        var previous = opening.stage();
        var stage = opening.sample(now, red, blue);
        if (stage != previous && TacticalTrace.enabled())
            traceOpening(level, match.red, match.blue, stage.name(), opening.scheduledAt(), red, blue);
        if (stage == ArenaOpeningGate.Stage.OPEN) return true;
        if (stage == ArenaOpeningGate.Stage.WAITING) {
            if (stage != previous) chat(level, Component.literal("等待双方实体加载，暂不开战。"));
            return false;
        }
        LOGGER.warn("Arena opening aborted: {} red={} {} blue={} {}", stage, match.red.code(), red, match.blue.code(), blue);
        chat(level, Component.literal("双方未能完整就绪，本局取消，不计胜负。").withStyle(ChatFormatting.YELLOW));
        stop(level, manager);
        return false;
    }

    void tick(ServerLevel level, SquadManager manager, long now) {
        if (!active()) return;
        prunePlayers(level);
        level.resetEmptyTime(); // Keep the arena chunks/entities alive through countdown, fight and aftermath.
        if (cleanupAt >= 0) {
            if (now >= cleanupAt) {
                announceCleanup(level, match);
                stop(level, manager);
            }
            return;
        }
        if (SquadManager.limit() == 0 || level.getDifficulty() == Difficulty.PEACEFUL) {
            stop(level, manager);
            return;
        }
        if (!fighting()) {
            if (!openIfReady(level, manager, now)) return;
            // Field squads have no base or command post. Encounter.anchor is only the transient
            // coordinate where this formation appeared; it is never built, held or used for respawn.
            // Deployment is not contact: search roughly toward the opponent's starting direction,
            // and only real Perception contact grants a target.
            match.red.state = CombatState.SEARCH;
            match.blue.state = CombatState.SEARCH;
            TacticalTrace.log(level, null, null, "ARENA_FIGHT", "redId", match.red.code(), "blueId", match.blue.code(),
                    "maxTicks", TacticalConfig.ARENA_MAX_MATCH_TICKS.get(), "approach", "mutual_spawn_search",
                    "separation", openingSeparation(match), "redSpawn", match.red.anchor, "blueSpawn", match.blue.anchor);
            announceSearch(level);
        }
        if (!contactAnnounced && (match.red.target != null || match.blue.target != null)) {
            contactAnnounced = true;
            var snapshot = snapshot(level, now);
            long elapsed = snapshot.elapsedTicks();
            TacticalTrace.log(level, null, null, "ARENA_CONTACT", "redId", match.red.code(), "blueId", match.blue.code(),
                    "ticks", elapsed, "redSighted", match.red.target != null, "blueSighted", match.blue.target != null);
            chat(level, Component.literal("首次真实接敌：").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(contactDescription(match.red.target != null, match.blue.target != null,
                            snapshot.redAlive(), snapshot.blueAlive(), elapsed)).withStyle(ChatFormatting.WHITE)));
        }
        evaluate(level, manager, now);
    }

    private static double openingSeparation(Match match) {
        return Math.hypot(match.red.anchor.x - match.blue.anchor.x, match.red.anchor.z - match.blue.anchor.z);
    }

    private static String contactDescription(boolean red, boolean blue, int redAlive, int blueAlive, long ticks) {
        String who = red && blue ? "红蓝双方均已发现敌人" : red ? "红队已发现蓝队" : "蓝队已发现红队";
        return who + "（第 " + ticks + " tick；当前红" + redAlive + "人、蓝" + blueAlive + "人）。";
    }

    private static String point(Vec3 p) {
        return String.format(Locale.ROOT, "(%.1f, %.1f, %.1f)", p.x, p.y, p.z);
    }

    private static void chat(ServerLevel level, Component message) {
        Component line = Component.literal("[测试对抗] ").withStyle(ChatFormatting.GOLD).append(message);
        for (ServerPlayer player : List.copyOf(level.players())) player.sendSystemMessage(line);
    }

    private static void announceSpawn(ServerLevel level, Encounter red, Encounter blue, int redCount, int blueCount) {
        chat(level, Component.literal("红队 " + red.doctrine.id() + "（" + redCount + "人）已生成于 "
                        + point(red.anchor) + "。").withStyle(ChatFormatting.RED));
        chat(level, Component.literal("蓝队 " + blue.doctrine.id() + "（" + blueCount + "人）已生成于 "
                        + point(blue.anchor) + "；两队相距 " + String.format(Locale.ROOT, "%.1f", Math.hypot(
                        red.anchor.x - blue.anchor.x, red.anchor.z - blue.anchor.z)) + " 格。").withStyle(ChatFormatting.BLUE));
        chat(level, Component.literal("倒计时结束后，双方将从各自生成处朝对方生成处方向搜索接敌。").withStyle(ChatFormatting.GRAY));
    }

    private static void announceSearch(ServerLevel level) {
        chat(level, Component.literal("倒计时结束，双方开始向对方生成处搜索，首次真实目击前不锁定目标。")
                .withStyle(ChatFormatting.YELLOW));
    }

    private static void announceResult(ServerLevel level, ArenaRules.Snapshot snapshot, ArenaOutcome outcome) {
        String verdict = switch (outcome) {
            case RED_WIN -> "红队胜利！";
            case BLUE_WIN -> "蓝队胜利！";
            case DRAW -> "双方战平！";
            default -> outcome.name();
        };
        ChatFormatting color = outcome == ArenaOutcome.RED_WIN ? ChatFormatting.RED
                : outcome == ArenaOutcome.BLUE_WIN ? ChatFormatting.BLUE : ChatFormatting.GOLD;
        String seconds = String.format(Locale.ROOT, "%.1f", snapshot.elapsedTicks() / 20.0);
        chat(level, Component.literal(verdict + " ").withStyle(color)
                .append(Component.literal("用时 " + snapshot.elapsedTicks() + " tick（" + seconds + " 秒），存活红"
                        + snapshot.redAlive() + " : 蓝" + snapshot.blueAlive() + "。实体保留3秒供观察后清理。")
                        .withStyle(ChatFormatting.WHITE)));
    }

    private static void announceCleanup(ServerLevel level, Match match) {
        chat(level, Component.literal("战后展示3秒结束，双方 " + (match.red.initialSize + match.blue.initialSize)
                + " 名成员实体及弹丸已清理。可用 /tacztactical arena start 再次测试。").withStyle(ChatFormatting.GRAY));
    }

    /**
     * Latch only on positive combat damage exchanged with a roster during the fight.
     * Creative/spectator presence alone is not participation; active creative attacks still count.
     * No player name or UUID is written to the trace, and leaving the area does not restart the clock.
     */
    private void notePlayer(ServerLevel level, ServerPlayer player, UUID squadId, String evidence) {
        if (!fighting() || player == null || player.level() != level || !player.isAlive()
                || player.isRemoved() || player.isSpectator() || squadId == null
                || !(squadId.equals(match.red.id) || squadId.equals(match.blue.id))) return;
        // Explicit members already count towards score. Only outside interference disables the deadline.
        if (playerTeam(player.getUUID()) != null || !playerCombatants.add(player.getUUID())) return;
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
        if (fighting() && (out(match.red) || out(match.blue))) evaluate(level, manager, now);
    }

    static boolean out(Encounter e) {
        return e.withdrawn || e.state == CombatState.ENDED || e.state == CombatState.DEAD
                || e.members.isEmpty() && e.humans.isEmpty();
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
        for (UUID id : team.humans) {
            ServerPlayer player = ArenaPlayers.loaded(level, id);
            if (player == null) continue;
            alive++;
            health += player.getHealth();
        }
        return new Strength(alive, health);
    }

    private ArenaRules.Snapshot snapshot(ServerLevel level, long now) {
        var red = strength(level, match.red);
        var blue = strength(level, match.blue);
        return new ArenaRules.Snapshot(red.alive, red.health, blue.alive, blue.health,
                out(match.red), out(match.blue), match.opening.elapsed(now), TacticalConfig.ARENA_MAX_MATCH_TICKS.get(),
                playerInvolved());
    }

    private void evaluate(ServerLevel level, SquadManager manager, long now) {
        if (!fighting()) return;
        var snapshot = snapshot(level, now);
        ArenaOutcome outcome = ArenaRules.evaluate(snapshot);
        if (!ArenaRules.finished(outcome)) return;
        String fields = report(match.red, match.blue, snapshot, outcome) + match.players.summary();
        lastResult = "ARENA_RESULT " + fields;
        TacticalTrace.result(level, fields);
        LOGGER.info("{}", lastResult);
        // Announce and freeze immediately, but leave the resolved scene in place for 3 seconds.
        decidedOutcome = outcome;
        cleanupAt = now + ArenaRules.RESULT_LINGER_TICKS;
        match.players.close();
        TacticalTrace.log(level, null, null, "ARENA_AFTERMATH", "redId", match.red.code(), "blueId", match.blue.code(),
                "winner", outcome, "cleanupAt", cleanupAt, "lingerTicks", ArenaRules.RESULT_LINGER_TICKS);
        announceResult(level, snapshot, outcome);
    }

    String status(ServerLevel level) {
        if (!active()) return "arena=idle";
        prunePlayers(level);
        long now = level.getGameTime();
        String state = cleanupAt >= 0
                ? "arena=aftermath winner=" + decidedOutcome + " cleanupIn=" + Math.max(0, cleanupAt - now) + " "
                : fighting() ? "arena=fighting "
                : match.opening.stage() == ArenaOpeningGate.Stage.WAITING
                ? "arena=waiting_for_roster waited=" + Math.max(0, now - match.opening.scheduledAt()) + " "
                : "arena=countdown remaining=" + Math.max(0, match.opening.scheduledAt() - now) + " ";
        if (cleanupAt >= 0) return state + lastResult + match.deploymentSummary;
        return state + report(match.red, match.blue, snapshot(level, now), ArenaOutcome.ONGOING)
                + match.players.summary() + match.deploymentSummary;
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
                "fighting", fighting(), "projectiles", projectiles.size());
        old.players.close();
        match = null;
        cleanupAt = -1;
        decidedOutcome = null;
        contactAnnounced = false;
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
