package com.example.tacztactical.runtime;

import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.example.tacztactical.runtime.MonsterDefensePolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class MonsterIsolationBoundaryTest {
    @Test void protectionDoesNotAuthorizeFiringAtRivalsOrBosses() {
        assertTrue(blockTarget(Pillager.class, false, true));
        for (Class<?> type : List.of(Pillager.class, WitherBoss.class, Player.class))
            assertFalse(defendAgainst(type, "minecraft"));
        for (Class<?> type : List.of(Zombie.class, Skeleton.class, Spider.class)) {
            assertTrue(defendAgainst(type, "minecraft"));
            assertFalse(defendAgainst(type, "custom"));
        }
    }

    @Test void bothVanillaAttackChannelsAreCoveredWithoutInterceptingCustomTargets() throws IOException {
        assertTrue(attackTarget(LivingChangeTargetEvent.LivingTargetType.MOB_TARGET));
        assertTrue(attackTarget(LivingChangeTargetEvent.LivingTargetType.BEHAVIOR_TARGET));
        assertFalse(attackTarget(new LivingChangeTargetEvent.ILivingTargetType() {}));
        var change = operations(TacticalEvents.class, "isolateMonsterAggro");
        assertTrue(change.containsAll(List.of("getTargetType", "getNewAboutToBeSetTarget", "blockTarget", "setCanceled")));
        assertFalse(change.contains("setTarget")); // never blank a legal previous target on cancellation
        var repair = operations(TacticalEvents.class, "clearRetaliation");
        assertTrue(repair.containsAll(List.of("getLastHurtByMob", "setLastHurtByMob", "ATTACK_TARGET", "HURT_BY_ENTITY", "eraseMemory")));
        assertFalse(repair.contains("getEntitiesOfClass"));
    }

    @Test void positionFailureAndFinalSpawnVetoAreNotInterchangeable() throws IOException {
        assertFalse(ICancellableEvent.class.isAssignableFrom(PositionCheck.class));
        var position = operations(TacticalEvents.class, "suppressNaturalMonsters");
        assertTrue(position.containsAll(List.of("blockReinforcement", "FAIL", "setResult")));
        assertFalse(position.contains("setCanceled"));
        assertTrue(operations(TacticalEvents.class, "suppressReinforcement")
                .containsAll(List.of("blockReinforcement", "setSpawnCancelled", "setCanceled")));
    }

    private static List<String> operations(Class<?> type, String method) throws IOException {
        ClassNode node = new ClassNode();
        try (var bytes = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var operations = new ArrayList<String>();
        for (var insn : node.methods.stream().filter(m -> m.name.equals(method)).findFirst().orElseThrow().instructions) {
            if (insn instanceof FieldInsnNode field) operations.add(field.name);
            if (insn instanceof MethodInsnNode call) operations.add(call.name);
        }
        return operations;
    }
}
