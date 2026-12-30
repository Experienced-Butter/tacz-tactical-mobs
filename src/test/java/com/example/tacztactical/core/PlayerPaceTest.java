package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerPaceTest {
    @Test void calibratedWalkAndRunAccelerateLikeVanillaPlayerWalkAndSprint() {
        assertEquals(1.0, MovementState.WALK.speedMultiplier());
        assertEquals(Math.sqrt(1.3), MovementState.RUN.speedMultiplier(), 1e-12);
        assertTrue(MovementState.RUN.speedMultiplier() > MovementState.WALK.speedMultiplier());
        assertEquals(PlayerPace.PLAYER_BASE_SPEED * PlayerPace.TACTICAL_PACE_FACTOR,
                PlayerPace.MOB_BASE_SPEED * PlayerPace.MOB_BASE_SPEED, 1e-12);
        for (double friction : new double[]{.4, .6, .8, .91}) {
            double walk = PlayerPace.mobAcceleration(PlayerPace.MOB_BASE_SPEED, MovementState.WALK.speedMultiplier(), friction);
            double run = PlayerPace.mobAcceleration(PlayerPace.MOB_BASE_SPEED, MovementState.RUN.speedMultiplier(), friction);
            double playerWalk = PlayerPace.playerAcceleration(PlayerPace.PLAYER_BASE_SPEED, friction);
            double playerSprint = PlayerPace.playerAcceleration(PlayerPace.PLAYER_BASE_SPEED * 1.3, friction);
            assertEquals(playerWalk * .9, walk, 1e-12);
            assertEquals(playerSprint * .9, run, 1e-12);
            assertEquals(PlayerPace.terminalBlocksPerTick(playerWalk, friction) * .9,
                    PlayerPace.terminalBlocksPerTick(walk, friction), 1e-12);
            assertEquals(PlayerPace.terminalBlocksPerTick(playerSprint, friction) * .9,
                    PlayerPace.terminalBlocksPerTick(run, friction), 1e-12);
        }
    }

    @Test void oldSprintingStackWasFarAboveSprintPaceAndRunStillCannotShoot() {
        double playerSprint = PlayerPace.playerAcceleration(PlayerPace.PLAYER_BASE_SPEED * 1.3, .6);
        double oldRawPillagerSprint = PlayerPace.mobAcceleration(0.35, 1.25, .6) * 1.3 * 1.3;
        double calibratedSprint = PlayerPace.mobAcceleration(PlayerPace.MOB_BASE_SPEED, MovementState.RUN.speedMultiplier(), .6);
        assertTrue(oldRawPillagerSprint > playerSprint * 2);
        assertTrue(oldRawPillagerSprint < playerSprint * 2.6);
        assertEquals(playerSprint * .9, calibratedSprint, 1e-12);
        assertTrue(MovementState.WALK.canShoot());
        assertFalse(MovementState.RUN.canShoot());
        assertTrue(PlayerPace.terminalBlocksPerTick(calibratedSprint, .6) > PlayerPace.terminalBlocksPerTick(
                PlayerPace.mobAcceleration(PlayerPace.MOB_BASE_SPEED, MovementState.WALK.speedMultiplier(), .6), .6));
    }
}
