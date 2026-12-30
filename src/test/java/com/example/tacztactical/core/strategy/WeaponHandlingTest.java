package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.example.tacztactical.core.Role.MACHINE_GUNNER;
import static com.example.tacztactical.core.strategy.WeaponHandling.Band.*;
import static org.junit.jupiter.api.Assertions.*;

class WeaponHandlingTest {
    @ParameterizedTest(name = "{0}: {5}, +{6} ticks")
    @CsvSource({
            "glock_17,  1.0, .16, .32, .05, LIGHT,    0",
            "hk_mp5a5,  2.5, .18, .32, .12, LIGHT,    0",
            "m1014,     3.8, .18, .40, .08, STANDARD, 1",
            "m4a1,      3.5, .20, .30, .18, STANDARD, 1",
            "rpk,       4.5, .17, .67, .23, STANDARD, 1",
            "fn_evolys, 5.5, .25, 1.0, .25, HEAVY,    2",
            "m700,      6.5, .30, .35, .20, HEAVY,    3",
            "pkm,      7.75, .30,1.23, .28, HEAVY,    4",
            "m249,      8.0, .30, 1.0, .25, HEAVY,    4",
            "m107,     10.5, .35,1.30, .33, HEAVY,    5"
    })
    void defaultPackSnapshots(String gun, double kg, double aim, double draw, double sprint,
                              WeaponHandling.Band expected, int ticks) {
        var handling = new WeaponHandling(kg, aim, draw, sprint);
        assertEquals(expected, handling.band(), gun);
        assertEquals(ticks, handling.settleBonusTicks(), gun);
        assertEquals(draw, handling.drawSeconds());
        assertEquals(sprint, handling.sprintSeconds());
        assertEquals(ticks, WeaponHandling.of(kg, aim).settleBonusTicks(), gun);
    }

    @Test void bandEdgesDependOnlyOnWeight() {
        assertEquals(LIGHT, WeaponHandling.of(3, 1).band());
        assertEquals(STANDARD, WeaponHandling.of(Math.nextUp(3.0), 0).band());
        assertEquals(STANDARD, WeaponHandling.of(5, 1).band());
        assertEquals(HEAVY, WeaponHandling.of(Math.nextUp(5.0), 0).band());
    }

    @Test void supportIsRoleAndWeightGatedRatherThanJustHeavy() {
        for (var role : Role.values()) assertEquals(role == MACHINE_GUNNER, WeaponHandling.of(6, 0).deliberateSupport(role));
        assertFalse(WeaponHandling.of(Math.nextDown(6.0), .30).deliberateSupport(MACHINE_GUNNER));
        assertFalse(WeaponHandling.of(4.5, .17).deliberateSupport(MACHINE_GUNNER));
        assertFalse(WeaponHandling.of(5.5, .25).deliberateSupport(MACHINE_GUNNER));
        assertTrue(WeaponHandling.of(7.75, .30).deliberateSupport(MACHINE_GUNNER));
        assertTrue(WeaponHandling.of(8, .30).deliberateSupport(MACHINE_GUNNER));
        assertFalse(WeaponHandling.of(10.5, .35).deliberateSupport(Role.SNIPER));
    }

    @Test void settleRoundsToNearestAndSaturatesBeforeNarrowing() {
        assertEquals(0, WeaponHandling.of(0, 0).settleBonusTicks());
        assertEquals(0, WeaponHandling.of(0, Math.nextDown(.4375)).settleBonusTicks());
        assertEquals(1, WeaponHandling.of(0, .4375).settleBonusTicks());
        assertEquals(5, WeaponHandling.of(Double.MAX_VALUE, 0).settleBonusTicks());
        assertEquals(5, WeaponHandling.of(0, Double.MAX_VALUE).settleBonusTicks());
        assertEquals(new WeaponHandling(8, .30, 0, 0), WeaponHandling.of(8, .30));
    }

    @ParameterizedTest
    @ValueSource(doubles = {-Double.MIN_VALUE, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void rejectsInvalidValuesInEveryField(double bad) {
        assertThrows(IllegalArgumentException.class, () -> new WeaponHandling(bad, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new WeaponHandling(0, bad, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new WeaponHandling(0, 0, bad, 0));
        assertThrows(IllegalArgumentException.class, () -> new WeaponHandling(0, 0, 0, bad));
    }
}
