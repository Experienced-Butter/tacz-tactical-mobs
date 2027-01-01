package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCapacity;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.Level;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class SquadCommands {
    private static final List<String> IDS = Arrays.stream(TacticalDoctrine.values()).map(TacticalDoctrine::id).toList();
    private static final TacticalDoctrine DEFAULT = TacticalDoctrine.defaultDoctrine();
    private SquadCommands() {}

    private static RequiredArgumentBuilder<CommandSourceStack, String> doctrine(String name) {
        return argument(name, StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(IDS, b));
    }

    private static TacticalDoctrine parse(CommandContext<CommandSourceStack> c, String name) {
        return TacticalDoctrine.byId(getString(c, name)).orElse(null);
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var size = argument("requestedSize", IntegerArgumentType.integer(1, SquadPlanner.MAX_SQUAD_SIZE))
                .executes(c -> sized(c, null, DEFAULT));
        for (Role role : List.of(Role.CAPTAIN, Role.SNIPER, Role.MACHINE_GUNNER)) {
            size.then(literal(role.name().toLowerCase(Locale.ROOT))
                    .executes(c -> sized(c, role, DEFAULT))
                    .then(doctrine("doctrine").executes(c -> sized(c, role, parse(c, "doctrine")))));
        }
        size.then(doctrine("doctrine").executes(c -> sized(c, null, parse(c, "doctrine"))));
        var players = argument("players", IntegerArgumentType.integer(1, 64))
                .executes(c -> spawn(c.getSource(), getInteger(c, "players"), 0, null, DEFAULT)).then(size);
        // Use literals next to a numeric argument: a word argument would also accept numbers.
        for (var d : TacticalDoctrine.values()) {
            players.then(literal(d.id()).executes(c -> spawn(c.getSource(), getInteger(c, "players"), 0, null, d)));
        }
        var spawn = literal("spawn").executes(c -> spawn(c.getSource(), 1, 0, null, DEFAULT)).then(players);
        var blue = doctrine("blueDoctrine").executes(c -> start(c, 4, 0))
                .then(literal("large").then(argument("players", IntegerArgumentType.integer(1, 64))
                        .then(argument("requestedSize", IntegerArgumentType.integer(1, SquadCapacity.LARGE_BATTLE.maximum()))
                                .executes(c -> start(c, getInteger(c, "players"), getInteger(c, "requestedSize"),
                                        ArenaComposition.Mode.LARGE)))))
                // Brigadier's word() stops at commas and colons. Consume the tail, then validate exactly two specs.
                .then(literal("custom").executes(c -> arenaError(c.getSource(), "failure", "无法启动竞技场：%s", ArenaComposition.USAGE))
                        .then(argument("rosters", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of(
                                        "CAPTAIN,SNIPER:2 CAPTAIN,MACHINE_GUNNER:2",
                                        "CAPTAIN,SNIPER:2,RIFLEMAN:9 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:9"), b))
                                .executes(c -> start(c, 0, 0, ArenaComposition.Mode.CUSTOM))))
                .then(argument("players", IntegerArgumentType.integer(1, 64))
                        .executes(c -> start(c, getInteger(c, "players"), 0))
                        .then(argument("requestedSize", IntegerArgumentType.integer(1, SquadPlanner.MAX_SQUAD_SIZE))
                                .executes(c -> start(c, getInteger(c, "players"), getInteger(c, "requestedSize")))));
        dispatcher.register(literal("tacztactical").requires(s -> s.hasPermission(2))
                .then(literal("squad").then(spawn)
                        .then(literal("list").executes(c -> list(c.getSource(), false)))
                        .then(literal("clear").executes(c -> clear(c.getSource()))))
                .then(literal("bounty").then(literal("spawn").executes(c -> spawn(c.getSource(), 1, 1, Role.BOUNTY_HUNTER, DEFAULT))))
                .then(literal("arena")
                        .then(literal("start").then(doctrine("redDoctrine").then(blue)))
                        .then(literal("join").then(argument("side", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("red", "blue"), b))
                                .executes(c -> membership(c.getSource(), getString(c, "side")))))
                        .then(literal("leave").executes(c -> membership(c.getSource(), null)))
                        .then(literal("status").executes(c -> arenaInfo(c.getSource(), false)))
                        .then(literal("result").executes(c -> arenaInfo(c.getSource(), true)))
                        .then(literal("stop").executes(c -> stop(c.getSource()))))
                .then(literal("debug").then(literal("state").executes(c -> list(c.getSource(), true)))));
    }

    private static int sized(CommandContext<CommandSourceStack> c, Role special, TacticalDoctrine doctrine) {
        return spawn(c.getSource(), getInteger(c, "players"), getInteger(c, "requestedSize"), special, doctrine);
    }

    private static int start(CommandContext<CommandSourceStack> c, int players, int requested) {
        return start(c, players, requested, ArenaComposition.Mode.LEGACY);
    }

    private static int start(CommandContext<CommandSourceStack> c, int players, int requested, ArenaComposition.Mode mode) {
        CommandSourceStack source = c.getSource();
        var red = parse(c, "redDoctrine");
        var blue = parse(c, "blueDoctrine");
        if (red == null || blue == null) return invalidDoctrine(source);
        ServerLevel level = source.getLevel();
        SquadManager manager = SquadManager.get(level);
        String error;
        if (mode == ArenaComposition.Mode.CUSTOM) {
            ArenaComposition custom;
            try {
                custom = ArenaComposition.custom(getString(c, "rosters"));
            } catch (IllegalArgumentException invalid) {
                return arenaError(source, "failure", "无法启动竞技场：%s", invalid.getMessage() + "。" + ArenaComposition.USAGE);
            }
            error = manager.arena.start(level, manager, source.getPosition(), red, blue, random -> custom);
        } else if (mode == ArenaComposition.Mode.LARGE) {
            error = manager.arena.start(level, manager, source.getPosition(), red, blue,
                    random -> ArenaComposition.large(red, blue, players, requested, random));
        } else {
            error = manager.arena.start(level, manager, source.getPosition(), red, blue, players, requested);
        }
        if (error != null) return arenaError(source, "failure", "无法启动竞技场：%s", error);
        source.sendSuccess(() -> arenaText("start", "竞技场已部署：%s", manager.arena.status(level)), true);
        return 1;
    }

    private static int membership(CommandSourceStack source, String word) {
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player))
            return arenaError(source, "member_player", "该命令只能由玩家执行。");
        ServerLevel level = source.getServer().overworld();
        ArenaDirector arena = SquadManager.get(level).arena;
        if (word == null) {
            if (!arena.leave(player.getUUID())) return arenaError(source, "not_joined", "你不在当前竞技场队伍中。");
            source.sendSuccess(() -> arenaText("left", "你已离开竞技场队伍。"), false);
            return 1;
        }
        var side = ArenaPlayers.Side.parse(word);
        if (side == null) return arenaError(source, "bad_side", "队伍必须是 red 或 blue。");
        String error = arena.join(level, player, side);
        if (error != null) return arenaError(source, "join_error", "%s", error);
        source.sendSuccess(() -> arenaText("joined", "你已加入 %s 队，手动参战；死亡或出界将离队。", side.name()), false);
        return 1;
    }

    private static int arenaInfo(CommandSourceStack source, boolean result) {
        ServerLevel level = source.getServer().overworld();
        ArenaDirector arena = SquadManager.get(level).arena;
        String last = arena.lastResult();
        if (result && last == null) return arenaError(source, "no_result", "尚无已结算的竞技场对局。");
        var team = source.getEntity() == null ? null : arena.playerTeam(source.getEntity().getUUID());
        String text = result ? last : arena.status(level) + (!arena.active() && last != null ? " 最近结果：" + last : "")
                + (team == null ? "" : team.id.equals(arena.redSquad()) ? " yourTeam=red" : " yourTeam=blue");
        source.sendSuccess(() -> result ? arenaText("result", "最近战果：%s", text)
                : arenaText("status", "竞技场状态：%s", text), false);
        return 1;
    }

    private static int stop(CommandSourceStack source) {
        ServerLevel level = source.getServer().overworld();
        SquadManager manager = SquadManager.get(level);
        if (!manager.arena.stop(level, manager)) return arenaError(source, "inactive", "当前没有进行中的竞技场对局。");
        source.sendSuccess(() -> arenaText("stop", "竞技场已停止，两队已清理，不计战果。"), true);
        return 1;
    }

    private static Component arenaText(String key, String fallback, Object... args) {
        return Component.translatableWithFallback("message.tacztactical.command.arena." + key, fallback, args);
    }

    private static int arenaError(CommandSourceStack source, String key, String fallback, Object... args) {
        source.sendFailure(arenaText(key, fallback, args));
        return 0;
    }

    private static int invalidDoctrine(CommandSourceStack source) {
        source.sendFailure(Component.translatableWithFallback("message.tacztactical.command.doctrine.invalid",
                "未知流派，可用：%s", String.join(", ", IDS)));
        return 0;
    }

    private static int clear(CommandSourceStack source) {
        ServerLevel level = source.getServer().overworld();
        SquadManager manager = SquadManager.get(level);
        int count = manager.squads.size();
        manager.arena.stop(level, manager);
        for (Encounter squad : List.copyOf(manager.squads.values())) manager.retire(level, squad);
        source.sendSuccess(() -> Component.literal("已撤销 " + count + " 场遭遇。"), true);
        return count;
    }

    private static int list(CommandSourceStack source, boolean detail) {
        ServerLevel level = source.getServer().overworld();
        SquadManager manager = SquadManager.get(level);
        source.sendSuccess(() -> Component.literal("遭遇 " + manager.squads.size() + "，普通枪手 " + manager.count()
                + "/" + SquadManager.limit()), false);
        if (detail) {
            arenaInfo(source, false);
            if (manager.arena.active() && manager.arena.lastResult() != null) arenaInfo(source, true);
        }
        for (Encounter e : manager.squads.values()) {
            source.sendSuccess(() -> Component.literal(e.code() + " " + e.state + (e.paused() ? " 离线挂起" : "")
                    + " 成员 " + e.members.size() + "/" + e.initialSize + " 阵地 " + BlockPos.containing(e.anchor).toShortString()
                    + " doctrine=" + e.doctrine.id() + " targetKind=" + e.targetKind + " arena=" + e.arena
                    + (e.waiting() ? " 等待余刻 " + Math.max(0, e.waitUntil - (e.paused() ? e.pausedAt : level.getGameTime())) : "")
                    + (e.command == null ? "" : " 指令 " + e.command.type())), false);
            if (!detail) continue;
            source.sendSuccess(() -> Component.literal("  faction=" + e.faction + " rival=" + e.rival + " target=" + e.target
                    + " shots=" + e.shots() + " hits=" + e.confirmedHits + " reloads=" + e.reloads()), false);
            for (var m : e.members.values()) {
                String gun = level.getEntity(m.id) instanceof Pillager p ? TaczGunAdapter.snapshot(p)
                        .map(g -> g.gunId() + " 弹量 " + g.loadedRounds() + (g.reloading() ? " 换弹" : ""))
                        .orElse("无可用枪械") : "未加载";
                source.sendSuccess(() -> Component.literal("  " + m.role + " " + m.movement + " " + gun
                        + " 开火 " + m.shots + " 换弹 " + m.reloads + (m.warned ? " 已警告" : "")), false);
            }
        }
        return manager.squads.size();
    }

    private static int fail(CommandSourceStack source, String reason) {
        source.sendFailure(Component.literal(reason));
        return 0;
    }

    private static int spawn(CommandSourceStack source, int players, int requested, Role special, TacticalDoctrine doctrine) {
        if (doctrine == null) return invalidDoctrine(source);
        ServerLevel level = source.getLevel();
        if (level.dimension() != Level.OVERWORLD) return fail(source, "战术遭遇仅在主世界生成。");
        if (level.getDifficulty() == Difficulty.PEACEFUL) return fail(source, "和平难度无法保留掠夺者。");
        if (SquadManager.limit() == 0) return fail(source, "战术 AI 未启用或配置尚未加载。");
        SquadManager manager = SquadManager.get(level);
        // An operator may pre-deploy via execute positioned, even with no players online.
        var roles = SquadDeployment.roles(doctrine, players, requested, special, new Random(level.random.nextLong()));
        if (roles.size() + manager.count() > SquadManager.limit()) return fail(source, "超过枪手上限，请先清理已有遭遇。");
        var positions = SquadDeployment.formation(level, source.getPosition(), roles.size(), null);
        var result = SquadDeployment.deploy(level, manager, roles, positions, doctrine, source.getPosition(), null);
        if (result.squad() == null) return fail(source, result.error());
        Encounter e = result.squad();
        String adjusted = requested > 0 && roles.size() != requested ? "（人数档位调整为 " + roles.size() + " 人）" : "";
        source.sendSuccess(() -> Component.literal("已部署 " + e.code() + " " + roles + adjusted + "，阵地 "
                + BlockPos.containing(e.anchor).toShortString() + " doctrine=" + doctrine.id()), true);
        return roles.size();
    }
}
