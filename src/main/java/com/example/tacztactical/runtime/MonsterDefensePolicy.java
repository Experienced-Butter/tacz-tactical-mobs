package com.example.tacztactical.runtime;

import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponKnowledge;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;

import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;

import java.util.function.Supplier;
import java.util.stream.DoubleStream;

/** No world access, target lookup, RNG or combat receipts. */
final class MonsterDefensePolicy {
    static final int RANGE = 24, CLOSE = 6;

    private MonsterDefensePolicy() {}

    static boolean ordinary(Class<?> entity, boolean tactical) {
        return !tactical && Mob.class.isAssignableFrom(entity) && Enemy.class.isAssignableFrom(entity);
    }

    static boolean attackTarget(LivingChangeTargetEvent.ILivingTargetType type) {
        return type == LivingChangeTargetEvent.LivingTargetType.MOB_TARGET
                || type == LivingChangeTargetEvent.LivingTargetType.BEHAVIOR_TARGET;
    }

    /** Aggro filtering is asymmetric: being protected from a mob does not grant permission to shoot it. */
    static boolean defendAgainst(Class<?> entity, String namespace) {
        return "minecraft".equals(namespace) && ordinary(entity, false) && !Pillager.class.isAssignableFrom(entity)
                && !WitherBoss.class.isAssignableFrom(entity) && !EnderDragon.class.isAssignableFrom(entity);
    }

    static boolean blockTarget(Class<?> source, boolean tactical, boolean targetTactical) {
        return targetTactical && ordinary(source, tactical);
    }

    static boolean stopPursuit(boolean clearedPursuit, boolean goal, boolean attack, boolean walk) {
        return clearedPursuit && !goal && !attack && !walk;
    }

    static boolean pendingSpawn(boolean sameLevel, boolean added, boolean removed, double x, double y, double z) {
        return sameLevel && !added && !removed && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    static boolean blockSpawn(MobSpawnType type, boolean enabled, Class<?> entity, boolean tactical, int radius,
                              Supplier<DoubleStream> memberDistancesSquared) {
        return enabled && type == MobSpawnType.REINFORCEMENT && ordinary(entity, tactical)
                && memberDistancesSquared.get().anyMatch(d -> d >= 0 && d <= (double) radius * radius);
    }

    static boolean threat(double distanceSq, double range, double closingSpeed, boolean engaged) {
        double limit = Math.min(range, engaged ? CLOSE : RANGE);
        return limit > 0 && distanceSq >= 0 && distanceSq <= limit * limit
                && (distanceSq <= CLOSE * CLOSE || Double.isFinite(closingSpeed) && closingSpeed >= .02);
    }

    static boolean available(boolean active, boolean busy, boolean wounded, boolean sprinting,
                             boolean reloading, int rounds, boolean canFire, long cooldownMs) {
        return active && !busy && !wounded && !sprinting && !reloading && rounds > 0 && canFire && cooldownMs <= 0;
    }

    /** Patrol squads have no opponent observation yet; missing knowledge is cautious, never a crash. */
    static TacticAdvisor.Advice advice(WeaponKnowledge local, long now) {
        return TacticAdvisor.advise(local == null ? null : local.primary(now));
    }
}
