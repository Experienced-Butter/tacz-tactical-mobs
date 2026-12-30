package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HazardRuntimeTest {
    @Test void onlyLivePrimedExplosivesTriggerSensorIncludingLastTick() {
        assertTrue(HazardSensor.liveCharge(true, 0));
        assertTrue(HazardSensor.liveCharge(true, 80));
        assertFalse(HazardSensor.liveCharge(true, -1));
        assertFalse(HazardSensor.liveCharge(false, 20));
    }

    private Encounter squad(boolean arena) {
        UUID id = UUID.randomUUID();
        return new Encounter(id, Vec3.ZERO, 1, id, TacticalDoctrine.LINE_INFANTRY, arena);
    }

    @Test void damagePermissionDoesNotGrantCreditOrPlayerSemantics() {
        Encounter red = squad(true), blue = squad(true), third = squad(false), otherArena = squad(true);
        red.rival = blue.id;
        assertTrue(TacticalEvents.allowDirectDamage(true, false, third.id, third.faction, true, red.id, red.faction));
        assertFalse(TacticalEvents.creditable(red, third));
        assertFalse(TacticalEvents.creditable(red, otherArena));
        assertFalse(TacticalEvents.creditable(red, null));
        assertFalse(TacticalEvents.creditable(third, red));
        assertTrue(TacticalEvents.creditable(red, blue));
        assertTrue(TacticalEvents.creditable(third, squad(false)));
        assertFalse(red.playerMode());
        assertTrue(red.participants.isEmpty());
    }

    @Test void traceOnlyIncludesAiIdentitiesAndStableNumericFields() {
        var squad = squad(false);
        var captain = squad.add(UUID.randomUUID(), Role.CAPTAIN);
        var player = UUID.fromString("abcdef12-0000-0000-0000-000000000001");
        squad.engage(player, 1234);
        String text = TacticalTrace.line(1234, 48012, "ORDER", squad, captain,
                "order", "SUPPRESS", "earlier", null, "targetDist", 11.52, "goal", new Vec3(-2, 64, 3.5));
        assertTrue(text.startsWith("tick=1234 day=2 time=12 event=ORDER squad=" + squad.code()));
        assertTrue(text.contains("doctrine=line_infantry arena=false state=ENGAGED"));
        assertTrue(text.contains("slot=0 role=CAPTAIN order=SUPPRESS earlier=- targetDist=11.52 goal=-2.00,64.00,3.50"));
        assertFalse(text.contains(player.toString()));
    }

    @Test void traceCannotInjectExtraFieldsOrLinesThroughValues() {
        String text = TacticalTrace.line(0, 23999, "DAMAGE", null, null, "cause", "熔岩\r\n event=DEATH\t", "amount", 2f);
        assertEquals("tick=0 day=0 time=23999 event=DAMAGE cause=熔岩___event_DEATH_ amount=2.00", text);
        assertEquals(1, text.lines().count());
    }
}
