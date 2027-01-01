package com.example.tacztactical.runtime;

import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponKnowledge;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.util.UUID;
import java.util.stream.DoubleStream;

import static com.example.tacztactical.runtime.MonsterDefensePolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class MonsterDefenseTest {
    @Test void missingOpponentKnowledgeIsCautiousRatherThanCrashingPatrolDefense() {
        assertEquals(TacticAdvisor.CAUTIOUS_MID, MonsterDefensePolicy.advice(null, 123L));
        assertNotNull(MonsterDefensePolicy.advice(new WeaponKnowledge(UUID.randomUUID()), 123L));
    }

    @Test void onlyOrdinaryEnemiesLoseAggroAndOnlyTowardTacticalMembers() {
        for (Class<?> type : new Class<?>[]{Zombie.class, Husk.class, Skeleton.class, Spider.class, CaveSpider.class}) {
            assertTrue(ordinary(type, false));
            assertTrue(blockTarget(type, false, true));
            assertFalse(blockTarget(type, false, false)); // player or unrelated mob
        }
        assertFalse(blockTarget(Pillager.class, true, true));
        assertFalse(ordinary(Pillager.class, true));
        assertFalse(ordinary(Player.class, false));
        assertFalse(ordinary(Cow.class, false));
    }

    @Test void onlyReinforcementsQueryTheRadiusAndNeverRoll() {
        var aid = MobSpawnType.REINFORCEMENT;
        for (var type : MobSpawnType.values()) if (type != aid)
            assertFalse(blockSpawn(type, true, Zombie.class, false, 48, () -> fail(type.name())));
        assertFalse(blockSpawn(aid, false, Zombie.class, false, 48, () -> fail("disabled")));
        assertFalse(blockSpawn(aid, true, Pillager.class, true, 48, () -> fail("tactical")));
        assertTrue(blockSpawn(aid, true, Zombie.class, false, 48, () -> DoubleStream.of(3000, 48 * 48)));
        assertFalse(blockSpawn(aid, true, Zombie.class, false, 48, () -> DoubleStream.of(48 * 48 + .01)));
        assertFalse(blockSpawn(aid, true, Zombie.class, false, 48, DoubleStream::empty));
    }

    @Test void personalRangeAndSightCannotBeReplacedByMotion() {
        assertTrue(threat(24 * 24, 40, .02, false));
        assertTrue(threat(36, 24, 0, true));
        assertFalse(threat(36.01, 24, .2, true));
        assertFalse(threat(577, 40, .2, false));
        assertFalse(threat(250, 12, .2, false));
        assertFalse(threat(250, 24, 0, false));
        assertFalse(threat(250, 24, -.1, false));
        assertFalse(Perception.inView(new Vec3(1, 0, 0), new Vec3(-10, 0, 0)));
        var body = new AABB(9, 0, -.4, 10, 2, .4);
        for (var blocker : new P0Diagnostics.Lane[]{P0Diagnostics.Lane.ALLY, P0Diagnostics.Lane.BLOCK, P0Diagnostics.Lane.UNLOADED})
            assertNull(FireControl.selectVisiblePoint(Vec3.ZERO, body, 24, true, point -> blocker, null));
        assertNotNull(FireControl.selectVisiblePoint(Vec3.ZERO, body, 24, true, point -> P0Diagnostics.Lane.PASS, null));
    }

    @Test void noShotsDuringOrdersCriticalWoundsSprintsOrGunService() {
        assertTrue(available(true, false, false, false, false, 1, true, 0));
        assertFalse(available(false, false, false, false, false, 1, true, 0));
        assertFalse(available(true, true, false, false, false, 1, true, 0));
        assertFalse(available(true, false, true, false, false, 1, true, 0));
        assertFalse(available(true, false, false, true, false, 1, true, 0));
        assertFalse(available(true, false, false, false, true, 1, true, 0));
        assertFalse(available(true, false, false, false, false, 0, true, 0));
        assertFalse(available(true, false, false, false, false, 1, false, 0));
        assertFalse(available(true, false, false, false, false, 1, true, 1));
    }

    @Test void damagePermissionsStaySeparateFromTargetCancellation() {
        UUID squad = UUID.randomUUID(), faction = UUID.randomUUID();
        assertTrue(TacticalEvents.allowStampedBullet(false, false, squad, faction, false, null, null));
        assertTrue(TacticalEvents.allowStampedBullet(true, true, squad, faction, false, null, null));
        assertFalse(TacticalEvents.allowStampedBullet(false, true, squad, faction, false, null, null));
        assertFalse(TacticalEvents.allowStampedBullet(true, true, squad, faction, true, squad, faction));
        assertFalse(TacticalEvents.allowDirectDamage(true, true, squad, faction, true, UUID.randomUUID(), faction));
    }

    private static MethodNode method(Class<?> type, String name) throws IOException {
        ClassNode node = new ClassNode();
        try (var bytes = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }

    @Test void actualZombieHurtFinalizesReinforcementsAndHandlersAreSubscribed() throws Exception {
        boolean reinforcement = false, finalizeAid = false;
        for (var instruction : method(Zombie.class, "hurt").instructions) {
            if (instruction instanceof FieldInsnNode field && field.name.equals("REINFORCEMENT")) reinforcement = true;
            if (instruction instanceof MethodInsnNode call && reinforcement &&
                    (call.name.equals("finalizeSpawn") || call.name.equals("onFinalizeSpawn"))) finalizeAid = true;
        }
        assertTrue(finalizeAid);
        assertNotNull(TacticalEvents.class.getMethod("isolateMonsterAggro", LivingChangeTargetEvent.class).getAnnotation(SubscribeEvent.class));
        assertNotNull(TacticalEvents.class.getMethod("suppressReinforcement", FinalizeSpawnEvent.class).getAnnotation(SubscribeEvent.class));
        assertNotNull(TacticalEvents.class.getMethod("suppressNaturalMonsters", MobSpawnEvent.PositionCheck.class).getAnnotation(SubscribeEvent.class));
    }

    @Test void actualTriggerIsIsolatedFromTeamReceiptsAndFocus() throws IOException {
        int triggers = 0;
        for (var instruction : method(MonsterDefense.class, "tick").instructions) {
            if (instruction instanceof MethodInsnNode call) {
                if (call.owner.endsWith("/TaczGunAdapter") && call.name.equals("shoot")) triggers++;
                assertFalse(call.owner.endsWith("/SupportWindow") || call.name.equals("recordDamage") || call.name.equals("hurt"));
            }
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD)
                assertFalse(java.util.Set.of("target", "shots", "sight", "lastSeen", "burst").contains(field.name));
            if (instruction instanceof LdcInsnNode ldc) assertNotEquals("TEAM_SHOT", ldc.cst);
        }
        assertEquals(1, triggers);
    }
}
