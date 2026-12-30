package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Point;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CloseQuartersPolicyTest {
    @Test void coverLoopBreaksOnlyInsideSixHorizontalBlocksRegardlessOfEyeHeight() {
        assertEquals(6.0, PeekController.CLOSE_COVER_BREAK);
        var eye = new Point(0, 65.62, 0);
        assertTrue(PeekController.closeQuarters(new Vec3(6, 63, 0), eye));
        assertTrue(PeekController.closeQuarters(new Vec3(-3, 70, 4), eye));
        assertFalse(PeekController.closeQuarters(new Vec3(6.01, 64, 0), eye));
        assertFalse(PeekController.closeQuarters(new Vec3(4, 64, 5), eye));
    }
}
