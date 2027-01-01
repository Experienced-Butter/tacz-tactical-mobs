package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static com.example.tacztactical.core.MovementState.RUN;
import static com.example.tacztactical.core.MovementState.WALK;
import static org.junit.jupiter.api.Assertions.*;

class RunTransferTest {
    private static final UUID TARGET = new UUID(3, 4);
    private static final Vec3 GOAL = new Vec3(23.5, 56, 73.5);
    private final Encounter.Member m = new Encounter.Member(new UUID(1, 2), Role.RIFLEMAN, 0);
    private final LeaderlessAdvance advance = new LeaderlessAdvance();
    private final LeaderlessAdvance.Leg leg = new LeaderlessAdvance.Leg(TARGET, GOAL, 49576);

    private static TaczGunAdapter.State gun(int rounds, boolean reload, boolean onlySprint) {
        return new TaczGunAdapter.State(ResourceLocation.parse("tacz:m4a1"), rounds, 30, false,
                reload, false, 0, 0, 0, false, false, false, false, false, 3, .2, .2, .2, onlySprint);
    }

    // Seed just the post-dispatch state: no world, fake navigation, or test-only production setters.
    private void terrain(String name, Object value) throws ReflectiveOperationException {
        var field = TerrainWalker.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(m.terrain, value);
    }

    @BeforeEach @SuppressWarnings("unchecked")
    void dispatched() throws ReflectiveOperationException {
        var field = LeaderlessAdvance.class.getDeclaredField("legs");
        field.setAccessible(true);
        ((Map<UUID, LeaderlessAdvance.Leg>) field.get(advance)).put(m.id, leg);
        terrain("goal", GOAL);
        terrain("mode", RUN);
        terrain("transfer", leg);
        m.movement = RUN;
        m.runGaitActive = true;
        m.needsDraw = false;
        m.reloadStarted = -1;
    }

    @Test void r45SprintDoesNotCancelItsOwnRunOrGrantFire() {
        var g = gun(30, false, true);
        for (long now = 49581; now < 49616; now++) {
            assertTrue(advance.continuingRun(m, TARGET, g, now));
            assertEquals(RUN, GunnerBrain.transferPace(m, true));
            assertFalse(g.canFire());
            assertFalse(m.movement.canShoot());
        }
        assertFalse(advance.continuingRun(m, TARGET, g, 49617));
        assertFalse(new LeaderlessAdvance().continuingRun(m, TARGET, g, 49581));
    }

    @Test void shortStepPaceWaitsForRealSprintAndDoesNotOverrideTurning() {
        assertEquals(WALK, GunnerBrain.transferPace(m, false));
        m.runGaitActive = false;
        m.runTurning = true;
        assertTrue(advance.continuingRun(m, TARGET, gun(30, false, true), 49582));
        assertEquals(WALK, GunnerBrain.transferPace(m, true));
        m.runTurning = false;
        assertEquals(WALK, GunnerBrain.transferPace(m, true));
        m.runGaitActive = true;
        assertEquals(RUN.speedMultiplier(), GunnerBrain.transferPace(m, true).speedMultiplier());
        m.movement = WALK;
        assertEquals(WALK, GunnerBrain.transferPace(m, true));
        assertFalse(advance.continuingRun(m, TARGET, gun(30, false, true), 49582));
    }

    @Test void onlyCompletedIntermediateProbeCanBridgeNavDone() {
        assertTrue(TerrainWalker.bridgeProbe(true, RUN, 2, 2, true));
        assertFalse(TerrainWalker.bridgeProbe(false, RUN, 2, 2, true));
        assertFalse(TerrainWalker.bridgeProbe(true, WALK, 2, 2, true));
        assertFalse(TerrainWalker.bridgeProbe(true, RUN, 2, 1, true));
        assertFalse(TerrainWalker.bridgeProbe(true, RUN, 2, 2, false));
        assertFalse(TerrainWalker.bridgeProbe(true, RUN, 0, 0, true));
    }

    @Test void replacementArrivalFailureAndReleaseCannotKeepRunning() throws ReflectiveOperationException {
        var g = gun(30, false, true);
        assertFalse(advance.continuingRun(m, m.id, g, 49581));
        terrain("goal", new Vec3(GOAL.x, GOAL.y, GOAL.z));
        assertFalse(advance.continuingRun(m, TARGET, g, 49581));
        terrain("goal", GOAL);
        terrain("parkedAt", BlockPos.containing(GOAL));
        assertFalse(advance.continuingRun(m, TARGET, g, 49581));
        terrain("parkedAt", null);
        terrain("failures", 3);
        assertFalse(advance.continuingRun(m, TARGET, g, 49581));
        terrain("failures", 0);
        advance.release(m, null, true); // Do not touch the hazard responder's navigation.
        assertFalse(advance.active(m.id));
        assertFalse(m.terrain.owns(GOAL));
        assertFalse(advance.continuingRun(m, TARGET, g, 49581));
    }

    @Test void reloadDryGunInjuryCooldownDangerAndRangeStillVeto() {
        var g = gun(30, false, true);
        assertFalse(advance.continuingRun(m, TARGET, gun(30, false, false), 49581));
        assertFalse(advance.continuingRun(m, TARGET, gun(0, false, true), 49581));
        assertFalse(advance.continuingRun(m, TARGET, gun(30, true, true), 49581));
        m.hurtUntil = 49582;
        assertFalse(advance.continuingRun(m, TARGET, g, 49581));
        m.nextShot = 49583;
        assertFalse(advance.continuingRun(m, TARGET, g, 49582));
        boolean permitted = advance.continuingRun(m, TARGET, g, 49583);
        assertTrue(permitted);
        assertFalse(LeaderlessAdvance.equipped(m.role, WeaponCategory.MID, true, permitted, 30, true, 49583, 49582, 8));
        assertNull(LeaderlessAdvance.waypoint(Vec3.ZERO, Vec3.ZERO, new Vec3(42, 0, 0), 42));
    }
}
