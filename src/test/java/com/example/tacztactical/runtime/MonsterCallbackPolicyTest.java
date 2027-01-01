package com.example.tacztactical.runtime;

import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;

import java.util.stream.DoubleStream;

import static com.example.tacztactical.runtime.MonsterDefensePolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class MonsterCallbackPolicyTest {
    @Test void stopOnlyTheAbandonedPursuitNeverAReplacementOrRepeatedCallback() {
        assertTrue(stopPursuit(true, false, false, false));
        assertFalse(stopPursuit(false, false, false, false));
        assertFalse(stopPursuit(true, true, false, false));
        assertFalse(stopPursuit(true, false, true, false));
        assertFalse(stopPursuit(true, false, false, true));
    }

    @Test void onlyPendingLocalReinforcementsHaveMutableSpawnFlags() {
        assertTrue(pendingSpawn(true, false, false, -10, -32, 90));
        assertFalse(pendingSpawn(true, true, false, -10, -32, 90));
        assertFalse(pendingSpawn(true, false, true, -10, -32, 90));
        assertFalse(pendingSpawn(false, false, false, -10, -32, 90));
        assertFalse(pendingSpawn(true, false, false, 0, Double.NaN, 0));
        assertFalse(pendingSpawn(true, false, false, Double.POSITIVE_INFINITY, 64, 0));
        assertFalse(pendingSpawn(true, false, false, 0, 64, Double.NEGATIVE_INFINITY));
        assertTrue(blockSpawn(MobSpawnType.REINFORCEMENT, true, Zombie.class, false, 48,
                () -> DoubleStream.of(2305, 2304)));
        assertFalse(blockSpawn(MobSpawnType.REINFORCEMENT, true, Pillager.class, true, 48, () -> fail("tactical spawn")));
    }

    @Test void isolationIsNeitherGeneralInvulnerabilityNorPermissionToShootTheSource() {
        assertFalse(attackTarget(null));
        assertFalse(TacticalEvents.tactical(null));
        assertFalse(blockTarget(Zombie.class, false, false));
        assertFalse(blockTarget(Player.class, false, true));
        assertFalse(blockTarget(Cow.class, false, true));
        assertFalse(blockTarget(Pillager.class, true, true));
        assertTrue(blockTarget(Pillager.class, false, true));
        assertFalse(defendAgainst(Pillager.class, "minecraft"));
        assertFalse(defendAgainst(Cow.class, "minecraft"));
    }
}
