package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NoPlanWindowTest {
    private static final UUID CAPTAIN = new UUID(0, 1), FOCUS = new UUID(0, 2), OTHER = new UUID(0, 3);
    private static final CommandState ROTATION = new CommandState(OrderType.SUPPRESS, 0, 0, 500);

    private static void refuse(NoPlanWindow w, long now) {
        w.tick(now, CAPTAIN, FOCUS, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, true, true);
    }

    private static void idle(NoPlanWindow w, long now) {
        w.tick(now, CAPTAIN, FOCUS, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, true, false);
    }

    @Test void repeatedNoActiveFireDecisionsEarnAWindowOnlyAfterGrace() {
        var w = new NoPlanWindow();
        for (int t = 1; t <= 15; t++) {
            if ((t - 1) % 5 == 0) refuse(w, t); else idle(w, t);
        }
        assertFalse(w.allows(15, CAPTAIN, FOCUS, ROTATION));
        refuse(w, 16);
        assertTrue(w.allows(16, CAPTAIN, FOCUS, ROTATION));
        for (int t = 17; t <= 20; t++) idle(w, t);
        assertTrue(w.allows(20, CAPTAIN, FOCUS, ROTATION));
        idle(w, 21);
        assertFalse(w.allows(21, CAPTAIN, FOCUS, ROTATION));
    }

    @Test void singleRefusalOrFreeTickCannotOpenOrSustainTheWindow() {
        var w = new NoPlanWindow();
        refuse(w, 1);
        for (int t = 2; t <= 17; t++) idle(w, t);
        assertFalse(w.allows(17, CAPTAIN, FOCUS, ROTATION));
        for (int t = 18; t <= 32; t++) {
            if ((t - 1) % 5 == 0) refuse(w, t); else idle(w, t);
        }
        assertFalse(w.allows(32, CAPTAIN, FOCUS, ROTATION));
        w.tick(33, CAPTAIN, FOCUS, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, false, true);
        assertFalse(w.allows(33, CAPTAIN, FOCUS, ROTATION));
    }

    @Test void issuerFocusOrOrderChangeRestartsTheEvidenceWindow() {
        var w = new NoPlanWindow();
        refuse(w, 1);
        for (int t = 2; t <= 19; t++) {
            if (t % 5 == 0) w.tick(t, CAPTAIN, OTHER, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, true, true);
            else w.tick(t, CAPTAIN, OTHER, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, true, false);
        }
        assertFalse(w.allows(15, CAPTAIN, OTHER, ROTATION));
        w.tick(20, CAPTAIN, OTHER, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, true, true);
        assertTrue(w.allows(20, CAPTAIN, OTHER, ROTATION));
        w.tick(21, OTHER, OTHER, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT, true, true);
        assertFalse(w.allows(21, OTHER, OTHER, ROTATION));
        var flank = new CommandState(OrderType.FLANK, 0, 0, 500);
        w.tick(22, CAPTAIN, OTHER, flank, Tempo.OPEN_DOCTRINE, true, true);
        assertFalse(w.allows(22, CAPTAIN, OTHER, ROTATION));
        assertFalse(w.allows(22, CAPTAIN, OTHER, flank));
        for (int t = 23; t <= 37; t++) {
            if (t % 5 == 2) w.tick(t, CAPTAIN, OTHER, flank, Tempo.OPEN_DOCTRINE, true, true);
            else w.tick(t, CAPTAIN, OTHER, flank, Tempo.OPEN_DOCTRINE, true, false);
        }
        assertTrue(w.allows(37, CAPTAIN, OTHER, flank));
    }

    @Test void onlyDeliveredRoutineRotationOrdersKeepTheExceptionNarrow() {
        assertTrue(NoPlanWindow.rotation(20, null, Tempo.DEFENSIVE));
        assertTrue(NoPlanWindow.rotation(501, ROTATION, Tempo.DEFENSIVE));
        assertFalse(NoPlanWindow.rotation(0, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT));
        assertFalse(NoPlanWindow.rotation(10, new CommandState(OrderType.SUPPRESS, 0, 10, 500),
                Tempo.BROKEN_FIRE_MOVEMENT));
        assertFalse(NoPlanWindow.rotation(11, new CommandState(OrderType.HOLD, 0, 0, 500),
                Tempo.BROKEN_FIRE_MOVEMENT));
        assertFalse(NoPlanWindow.rotation(11, new CommandState(OrderType.SCOUT, 0, 0, 500),
                Tempo.OPEN_DOCTRINE));
        assertFalse(NoPlanWindow.rotation(11, ROTATION, Tempo.PRESSURE));
        assertFalse(NoPlanWindow.rotation(11, ROTATION, Tempo.DEFENSIVE));
        assertTrue(NoPlanWindow.rotation(11, ROTATION, Tempo.BROKEN_FIRE_MOVEMENT));
        assertTrue(NoPlanWindow.rotation(11, new CommandState(OrderType.OVERWATCH, 0, 0, 500),
                Tempo.OPEN_DOCTRINE));
        assertTrue(NoPlanWindow.rotation(11, new CommandState(OrderType.FLANK, 0, 0, 500),
                Tempo.OPEN_DOCTRINE));
    }

    @Test void equippedLongGunRulesDoNotWeakenTheLegacyCaptainlessEligibility() {
        assertTrue(LeaderlessAdvance.equipped(Role.RIFLEMAN, WeaponCategory.MID, true, true, 30,
                false, 100, 90, 12));
        assertTrue(LeaderlessAdvance.eligible(Role.RIFLEMAN, WeaponCategory.MID, null, true, true, 30,
                false, 100, 90, 12));
        assertFalse(LeaderlessAdvance.eligible(Role.RIFLEMAN, WeaponCategory.MID, CAPTAIN, true, true, 30,
                false, 100, 90, 12));
        assertFalse(LeaderlessAdvance.equipped(Role.RIFLEMAN, WeaponCategory.CLOSE, true, true, 30,
                false, 100, 90, 12));
        assertFalse(LeaderlessAdvance.equipped(Role.RIFLEMAN, WeaponCategory.MID, true, true, 0,
                false, 100, 90, 12));
        assertFalse(LeaderlessAdvance.equipped(Role.RIFLEMAN, WeaponCategory.MID, true, true, 30,
                true, 100, 90, 12));
        assertFalse(LeaderlessAdvance.equipped(Role.RIFLEMAN, WeaponCategory.MID, true, true, 30,
                false, 100, 80, 12));
    }
}
