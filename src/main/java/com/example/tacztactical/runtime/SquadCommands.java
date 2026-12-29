package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import com.example.tacztactical.runtime.catalog.GunCatalog;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class SquadCommands {
    private static final int RADIUS = 26;
    private SquadCommands() {}

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var size = argument("requestedSize", IntegerArgumentType.integer(1, SquadPlanner.MAX_SQUAD_SIZE))
                .executes(c -> spawn(c.getSource(), getInteger(c, "players"), getInteger(c, "requestedSize"), Role.CAPTAIN));
        for (Role role : List.of(Role.CAPTAIN, Role.SNIPER, Role.MACHINE_GUNNER)) {
            size.then(literal(role.name().toLowerCase(Locale.ROOT))
                    .executes(c -> spawn(c.getSource(), getInteger(c, "players"), getInteger(c, "requestedSize"), role)));
        }
        var spawn = literal("spawn").executes(c -> spawn(c.getSource(), 1, 0, Role.CAPTAIN))
                .then(argument("players", IntegerArgumentType.integer(1, 64))
                        .executes(c -> spawn(c.getSource(), getInteger(c, "players"), 0, Role.CAPTAIN)).then(size));
        dispatcher.register(literal("tacztactical").requires(s -> s.hasPermission(2))
                .then(literal("squad").then(spawn)
                        .then(literal("list").executes(c -> list(c.getSource(), false)))
                        .then(literal("clear").executes(c -> clear(c.getSource()))))
                .then(literal("bounty").then(literal("spawn").executes(c -> spawn(c.getSource(), 1, 1, Role.BOUNTY_HUNTER))))
                .then(literal("debug").then(literal("state").executes(c -> list(c.getSource(), true)))));
    }

    private static int clear(CommandSourceStack source) {
        ServerLevel level = source.getServer().overworld();
        SquadManager manager = SquadManager.get(level);
        int count = manager.squads.size();
        for (Encounter squad : List.copyOf(manager.squads.values())) manager.retire(level, squad);
        source.sendSuccess(() -> Component.literal("已撤销 " + count + " 场遭遇。"), true);
        return count;
    }

    private static int list(CommandSourceStack source, boolean detail) {
        ServerLevel level = source.getServer().overworld();
        SquadManager manager = SquadManager.get(level);
        source.sendSuccess(() -> Component.literal("遭遇 " + manager.squads.size() + "，枪手 " + manager.count()
                + "/" + SquadManager.limit()), false);
        for (Encounter e : manager.squads.values()) {
            source.sendSuccess(() -> Component.literal(e.code() + " " + e.state + (e.paused() ? " 离线挂起" : "")
                    + " 成员 " + e.members.size() + "/" + e.initialSize + " 阵地 " + BlockPos.containing(e.anchor).toShortString()
                    + (e.waiting() ? " 等待余刻 " + Math.max(0, e.waitUntil - (e.paused() ? e.pausedAt : level.getGameTime())) : "")
                    + (e.command == null ? "" : " 指令 " + e.command.type())), false);
            if (!detail) continue;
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

    private static int spawn(CommandSourceStack source, int players, int requested, Role special) {
        ServerLevel level = source.getLevel();
        if (level.dimension() != Level.OVERWORLD) return fail(source, "战术遭遇仅在主世界生成。");
        // Operator/console scenarios may pre-deploy a patrol with `/execute positioned ...` before
        // anyone joins. Normal encounter discovery still requires a player to enter its awareness.
        if (level.getDifficulty() == Difficulty.PEACEFUL) return fail(source, "和平难度无法保留掠夺者。");
        if (SquadManager.limit() == 0) return fail(source, "战术 AI 未启用或配置尚未加载。");
        SquadManager manager = SquadManager.get(level);
        // Admin scenarios explicitly request a terrain template; the planner still enforces tier/elite caps.
        List<Role> roles = special == Role.BOUNTY_HUNTER ? List.of(special)
                : SquadPlanner.plan(players, requested == 0 ? SquadPlanner.plan(players).size() : requested,
                        new SquadPlanner.Terrain(true, true, true), special);
        if (roles.size() + manager.count() > SquadManager.limit()) return fail(source, "超过枪手上限，请先清理已有遭遇。");
        List<Vec3> positions = formation(level, source.getPosition(), roles.size());
        if (positions.isEmpty()) return fail(source, "附近已加载区块没有足够的安全地表，请换一个位置。");
        Encounter e = new Encounter(UUID.randomUUID(), positions.getFirst(), roles.size());
        List<Pillager> prepared = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            Role role = roles.get(i);
            Pillager mob = EntityType.PILLAGER.create(level);
            if (mob == null) return fail(source, "无法创建掠夺者。");
            Vec3 pos = positions.get(i);
            float yaw = level.random.nextFloat() * 360;
            if (role == Role.BOUNTY_HUNTER) {
                // Face the requested ambush lane; no live player position or target is assigned.
                Vec3 lane = source.getPosition().subtract(pos);
                yaw = (float) Math.toDegrees(Math.atan2(-lane.x, lane.z));
            }
            mob.moveTo(pos.x, pos.y, pos.z, yaw, 0);
            if (!level.noCollision(mob)) return fail(source, "编队位置被占用，请重试。");
            prepare(mob);
            mob.getPersistentData().putUUID(SquadManager.MARKER, e.id);
            mob.setCustomName(Component.translatable("entity.tacztactical.role." + role.name().toLowerCase(Locale.ROOT))
                    .withStyle(role == Role.CAPTAIN ? ChatFormatting.GOLD : ChatFormatting.GRAY));
            if (role == Role.CAPTAIN) {
                mob.setCustomNameVisible(true);
                mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                mob.setDropChance(EquipmentSlot.HEAD, 0);
            }
            var guns = GunCatalog.defaultsForRole(role.name());
            String gun = guns.get(level.random.nextInt(guns.size()));
            if (!TaczGunAdapter.equip(mob, TaczGunAdapter.createLoadedGun(ResourceLocation.parse(gun)))) {
                return fail(source, "无法装备 TaCZ 枪型 " + gun + "，请检查枪包与前置版本。");
            }
            prepared.add(mob);
            e.add(mob.getUUID(), role);
        }
        manager.squads.put(e.id, e); // Synchronous join events must be able to validate the entire roster.
        boolean committed = false;
        try {
            for (Pillager p : prepared) {
                if (!level.addFreshEntity(p)) return fail(source, "生成被拦截，已撤销整队。");
            }
            committed = true;
            manager.setDirty();
        } finally {
            if (!committed) manager.retire(level, e);
        }
        String adjusted = requested > 0 && roles.size() != requested ? "（人数档位调整为 " + roles.size() + " 人）" : "";
        source.sendSuccess(() -> Component.literal("已部署 " + e.code() + " " + roles + adjusted + "，阵地 "
                + BlockPos.containing(e.anchor).toShortString()), true);
        return roles.size();
    }

    static void prepare(Pillager mob) {
        mob.goalSelector.removeAllGoals(g -> true);
        mob.targetSelector.removeAllGoals(g -> true);
        mob.setTarget(null);
        mob.setCanJoinRaid(false);
        mob.setCanPickUpLoot(false);
        mob.setPersistenceRequired();
        mob.setSprinting(false);
    }

    private static List<Vec3> formation(ServerLevel level, Vec3 origin, int count) {
        double start = level.random.nextDouble() * Math.PI * 2;
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = start + attempt * Math.PI / 8;
            BlockPos center = BlockPos.containing(origin.add(RADIUS * Math.cos(angle), 0, RADIUS * Math.sin(angle)));
            List<Vec3> spots = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                int slot = (12 + i * 7) % 25;
                BlockPos column = center.offset((slot % 5 - 2) * 2, 0, (slot / 5 - 2) * 2);
                Vec3 pos = SquadTactics.surface(level, Vec3.atBottomCenterOf(column));
                if (pos == null) continue;
                if (!spots.isEmpty() && Math.abs(pos.y - spots.getFirst().y) > 3) continue;
                if (level.players().stream().anyMatch(p -> p.position().subtract(pos).horizontalDistanceSqr() <= 18 * 18)) continue;
                spots.add(pos);
                if (spots.size() == count) return spots;
            }
        }
        return List.of();
    }
}
