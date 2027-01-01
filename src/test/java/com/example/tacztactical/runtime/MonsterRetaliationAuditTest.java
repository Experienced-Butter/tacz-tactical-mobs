package com.example.tacztactical.runtime;

import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.monster.Zombie;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;

import static org.junit.jupiter.api.Assertions.*;

class MonsterRetaliationAuditTest {
    @Test void walkMemoryCanRecreateAPathSoStoppingNavigationAloneIsNotEnough() throws IOException {
        var calls = operations(TacticalEvents.class, "clearRetaliation");
        assertTrue(calls.contains("WALK_TARGET"));
        assertTrue(calls.contains("EntityTracker.getEntity"));
        assertFalse(calls.contains("EntityTracker.currentPosition"));
        assertFalse(calls.contains("Brain.eraseAllMemories"));
        assertTrue(calls.lastIndexOf("Brain.eraseMemory") < calls.indexOf("PathNavigation.stop"));
        assertTrue(calls.lastIndexOf("WALK_TARGET") > calls.lastIndexOf("Brain.eraseMemory"),
                "preserve unrelated walking orders when deciding whether to stop navigation");
    }

    @Test void unregisteredMemorySlotsAreCheckedBeforeEveryOptionalRead() throws IOException {
        var probe = operations(Brain.class, "hasMemoryValue");
        assertTrue(probe.contains("Brain.checkMemory"));
        assertFalse(probe.contains("Brain.getMemory"));
        var calls = operations(TacticalEvents.class, "clearRetaliation");
        for (int i = 0; i < calls.size(); i++) {
            if (!calls.get(i).equals("Brain.getMemory")) continue;
            String slot = calls.get(i - 1);
            assertEquals(List.of(slot, "Brain.hasMemoryValue", slot), calls.subList(i - 3, i));
        }
    }

    @Test void injuryAndFallbackMustYieldBeforeScanningOrStoppingTheShooter() throws IOException {
        var calls = operations(MonsterDefense.class, "tick");
        for (var deadline : List.of("hurtUntil", "fallbackUntil", "relocateUntil")) {
            assertTrue(calls.contains(deadline), deadline);
            assertTrue(calls.indexOf(deadline) < calls.indexOf("MonsterDefense.nearest"));
        }
        assertEquals(1, calls.stream().filter("TaczGunAdapter.shoot"::equals).count());
    }

    @Test void invalidMotionCannotEstablishAnApproachOutsideTheCloseZone() {
        assertFalse(MonsterDefensePolicy.threat(49, 24, Double.POSITIVE_INFINITY, false));
        assertTrue(MonsterDefensePolicy.threat(49, 24, .02, false));
        assertFalse(MonsterDefensePolicy.threat(49, 24, .02, true));
    }

    @Test void noMemberLookupForOtherSpawnSourcesAndNoCrossRadiusLeak() {
        for (var reason : MobSpawnType.values()) {
            if (reason == MobSpawnType.REINFORCEMENT) continue;
            assertFalse(MonsterDefensePolicy.blockSpawn(reason, true, Zombie.class, false, 48,
                    () -> fail("queried roster on " + reason)));
        }
        assertFalse(MonsterDefensePolicy.blockSpawn(MobSpawnType.REINFORCEMENT, true, Zombie.class,
                false, 48, () -> DoubleStream.of(Double.NaN, -1, Math.nextUp(48d * 48))));
    }

    private static List<String> operations(Class<?> type, String name) throws IOException {
        var node = new ClassNode();
        try (var stream = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        var calls = new ArrayList<String>();
        for (var op : node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow().instructions) {
            if (op instanceof FieldInsnNode field) calls.add(field.name);
            if (op instanceof MethodInsnNode call) calls.add(call.owner.substring(call.owner.lastIndexOf('/') + 1) + "." + call.name);
        }
        return calls;
    }
}
