package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCapacity;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.PlayerPace;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import com.example.tacztactical.runtime.catalog.GunCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** Shared, server-thread-only deployment. The entire roster exists before the first join callback. */
final class SquadDeployment {
    private SquadDeployment() {}

    record Result(Encounter squad, String error) {
        static Result failed(String error) { return new Result(null, error); }
    }

    static List<Role> roles(TacticalDoctrine doctrine, int players, int requested, Role special, RandomGenerator random) {
        if (special == Role.BOUNTY_HUNTER) return List.of(special);
        var roles = new ArrayList<>(DoctrinePlanner.plan(doctrine, players, requested, random));
        if (special != null && special.isSpecial() && players >= SquadPlanner.SPECIAL_MIN_PLAYERS && roles.size() >= 5) {
            if (!roles.removeIf(Role::isSpecial)) roles.removeLast();
            roles.add(special == Role.CAPTAIN ? 2 : roles.size(), special);
        }
        return List.copyOf(roles);
    }

    static boolean fits(boolean arena, int members, int positions) {
        SquadCapacity capacity = arena ? SquadCapacity.LARGE_BATTLE : SquadCapacity.LEGACY;
        return members >= 1 && members <= capacity.maximum() && positions == members;
    }

    // Bind prepared entities in slot order before publishing the encounter to join callbacks.
    static Encounter assemble(UUID id, Vec3 anchor, TacticalDoctrine doctrine, boolean arena,
                              List<Role> roles, List<UUID> ids) {
        if (!fits(arena, roles.size(), ids.size())) throw new IllegalArgumentException("Invalid deployment roster");
        Encounter squad = new Encounter(id, anchor, roles.size(), id, doctrine, arena);
        for (int i = 0; i < roles.size(); i++) squad.add(ids.get(i), roles.get(i));
        if (squad.members.size() != roles.size()) throw new IllegalArgumentException("Duplicate member UUID");
        return squad;
    }

    static Result deploy(ServerLevel level, SquadManager manager, List<Role> roles, List<Vec3> positions,
                         TacticalDoctrine doctrine, Vec3 center, ChatFormatting side) {
        boolean arena = side != null;
        if (!fits(arena, roles.size(), positions.size())) {
            return Result.failed("附近没有足够的安全地表，请换一个位置。");
        }
        if (!arena && roles.size() + manager.count() > SquadManager.limit()) return Result.failed("超过普通枪手上限。");
        UUID id = UUID.randomUUID();
        List<Pillager> prepared = new ArrayList<>();
        for (int i = 0; i < roles.size(); i++) {
            Role role = roles.get(i);
            Pillager mob = EntityType.PILLAGER.create(level);
            if (mob == null) return Result.failed("无法创建掠夺者。");
            Vec3 pos = positions.get(i);
            float yaw = level.random.nextFloat() * 360;
            if (arena || role == Role.BOUNTY_HUNTER) {
                Vec3 lane = center.subtract(pos);
                yaw = (float) Math.toDegrees(Math.atan2(-lane.x, lane.z));
            }
            mob.moveTo(pos.x, pos.y, pos.z, yaw, 0);
            mob.setYHeadRot(yaw);
            if (!level.noCollision(mob) || !level.isUnobstructed(mob)) return Result.failed("编队位置被占用，请重试。");
            prepare(mob);
            mob.getPersistentData().putUUID(SquadManager.MARKER, id);
            if (arena) mob.getPersistentData().putBoolean(TacticalEvents.ARENA, true);
            mob.setCustomName(Component.translatable("entity.tacztactical.role." + role.name().toLowerCase(Locale.ROOT))
                    .withStyle(arena ? side : role == Role.CAPTAIN ? ChatFormatting.GOLD : ChatFormatting.GRAY));
            mob.setCustomNameVisible(arena || role == Role.CAPTAIN);
            if (role == Role.CAPTAIN) {
                mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                mob.setDropChance(EquipmentSlot.HEAD, 0);
            }
            var guns = GunCatalog.defaultsForRole(role.name());
            String gun = guns.get(level.random.nextInt(guns.size()));
            if (!TaczGunAdapter.equip(mob, TaczGunAdapter.createLoadedGun(ResourceLocation.parse(gun)))) {
                return Result.failed("无法装备 TaCZ 枪型 " + gun + "，请检查枪包与前置版本。");
            }
            prepared.add(mob);
        }
        Encounter e = assemble(id, positions.getFirst(), doctrine, arena, roles,
                prepared.stream().map(Pillager::getUUID).toList());
        manager.squads.put(e.id, e);
        boolean committed = false;
        try {
            for (Pillager p : prepared) {
                if (!level.addFreshEntity(p)) return Result.failed("生成被拦截，已撤销整队。");
            }
            for (Pillager p : prepared) {
                var member = e.members.get(p.getUUID());
                TaczGunAdapter.snapshot(p).ifPresent(state -> FireControl.observeLoadout(level, e, member, state));
            }
            committed = true;
            manager.setDirty();
            return new Result(e, null);
        } finally {
            if (!committed) manager.retire(level, e);
        }
    }

    static void prepare(Pillager mob) {
        mob.goalSelector.removeAllGoals(g -> true);
        mob.targetSelector.removeAllGoals(g -> true);
        mob.setTarget(null);
        mob.setCanJoinRaid(false);
        mob.setCanPickUpLoot(false);
        mob.setPersistenceRequired();
        mob.setSprinting(false);
        var speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(PlayerPace.MOB_BASE_SPEED);
    }

    static boolean clearLane(ServerLevel level, Vec3 a, Vec3 b) {
        return Perception.loadedBetween(level, a, b) && level.clip(new ClipContext(a.add(0, 1.5, 0),
                b.add(0, 1.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    static Vec3 safeSpot(ServerLevel level, Vec3 requested) {
        Vec3 result = SquadTactics.surface(level, requested);
        if (result == null) return null;
        BlockPos feet = BlockPos.containing(result);
        var floor = level.getBlockState(feet.below());
        if (level.isOutsideBuildHeight(feet.above()) || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS)
                || floor.is(Blocks.POWDER_SNOW) || !level.getFluidState(feet.above()).isEmpty()
                || !level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()) return null;
        return result;
    }

    /** Prefer the player's rear half-plane for natural spawns. The distance veto applies to
     * every member and every player, even when a second player is just outside the local tier. */
    static List<Vec3> formation(ServerLevel level, Vec3 origin, int count, Vec3 look) {
        boolean natural = look != null;
        double start = natural ? Math.atan2(-look.z, -look.x) + (level.random.nextDouble() - .5) * .6
                : level.random.nextDouble() * Math.PI * 2;
        for (int attempt = 0; attempt < 16; attempt++) {
            int step = (attempt + 1) / 2 * (attempt % 2 == 0 ? 1 : -1);
            double angle = start + step * Math.PI / 8;
            int radius = natural ? 30 : 26;
            BlockPos center = BlockPos.containing(origin.add(radius * Math.cos(angle), 0, radius * Math.sin(angle)));
            List<Vec3> spots = new ArrayList<>();
            for (int i = 0; i < 25; i++) {
                int slot = (12 + i * 7) % 25;
                BlockPos column = center.offset((slot % 5 - 2) * 2, 0, (slot / 5 - 2) * 2);
                Vec3 pos = safeSpot(level, Vec3.atBottomCenterOf(column));
                if (pos == null || natural && Math.abs(pos.y - origin.y) > 8) continue;
                if (!spots.isEmpty() && Math.abs(pos.y - spots.getFirst().y) > 3) continue;
                int min = natural ? 24 : 18;
                if (level.players().stream().anyMatch(p -> p.position().subtract(pos).horizontalDistanceSqr() <= min * min)) continue;
                spots.add(pos);
                if (spots.size() == count) return spots;
            }
        }
        return List.of();
    }
}
