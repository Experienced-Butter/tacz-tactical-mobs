package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static com.example.tacztactical.core.MovementState.RUN;
import static com.example.tacztactical.core.MovementState.WALK;
import static org.junit.jupiter.api.Assertions.*;

class WalkingFireTest {
    private static final UUID TARGET = new UUID(0, 1), RIFLE = new UUID(0, 2), MG = new UUID(0, 3);
    private static final Vec3 FEET = new Vec3(2, 56, 52), EYE = FEET.add(0, 1.5, 0), POINT = new Vec3(2, 57, 104);
    private static final CoveringFire.Report REPORT = new CoveringFire.Report(TARGET, POINT, 100);
    private static final CoveringFire.Stride STEP = new CoveringFire.Stride(WALK, false, true, FEET.add(0, 0, -.15), FEET);
    private static final CoveringFire.Gun BASE = new CoveringFire.Gun(MG, Role.MACHINE_GUNNER,
            Role.MACHINE_GUNNER.defaultWeapon(), 72, 100, true, true, true, true, false);
    private final CoveringFire pair = new CoveringFire();

    private static CoveringFire.Gun rifle(int ammo, boolean free, boolean fit, boolean ready, boolean reload) {
        return new CoveringFire.Gun(RIFLE, Role.RIFLEMAN, Role.RIFLEMAN.defaultWeapon(), ammo, 30,
                free, false, fit, ready, reload);
    }

    private static TaczGunAdapter.State snapshot(int rounds) {
        return new TaczGunAdapter.State(ResourceLocation.parse("tacz:m4a1"), rounds, 30, false,
                false, false, 0, 75, 0, false, false, false, false, false, 3, .2, .2, .2, false);
    }

    private CoveringFire.Offer walk(long time) {
        return pair.walking(rifle(24, true, true, true, false), STEP, EYE, 42, TARGET, REPORT, time,
                () -> MG, POINT::equals);
    }

    @Test void r59ForwardRifleWithFreshVisualAndDecrementedMagazineGetsOnlyAreaFire() {
        var offer = walk(120);
        assertNotNull(offer);
        assertTrue(offer.walking());
        assertEquals(RIFLE, offer.shooter());
        assertEquals(RIFLE, offer.mover());
        assertEquals(MG, offer.anchor());
        assertEquals("SUPPRESSIVE", offer.intent());
        assertEquals("WALKING_FIRE", offer.source());
        assertTrue(FireControl.areaAllowed(Role.RIFLEMAN, false, false, EYE.distanceTo(POINT)));
        assertFalse(snapshot(23).aiming());
        var success = TaczGunAdapter.Shot.SUCCESS;
        assertFalse(pair.record(offer, FireControl.walkingOutcome(offer, success, "tacz:m4a1", null, 1, 9)));
        assertFalse(pair.record(offer, FireControl.walkingOutcome(offer, success, "tacz:m4a1", snapshot(24), 1, 9)));
        assertFalse(pair.record(offer, FireControl.walkingOutcome(offer, success, "tacz:other", snapshot(23), 1, 9)));
        assertFalse(pair.record(offer, FireControl.walkingOutcome(offer, TaczGunAdapter.Shot.COOL_DOWN,
                "tacz:m4a1", snapshot(23), 1, 9)));
        assertTrue(pair.record(offer, FireControl.walkingOutcome(offer, success, "tacz:m4a1", snapshot(23), 1, 9)));
    }

    @Test void stationaryAndMovingFireShareOneClockAndFailuresNeverClaimTheTurn() {
        var base = pair.offer(BASE, EYE, 46, TARGET, REPORT, 100, () -> RIFLE, p -> true);
        assertFalse(base.walking());
        assertTrue(pair.record(base, FireControl.Outcome.SHOT));
        assertNull(walk(104));
        var next = walk(105);
        assertFalse(pair.record(next, FireControl.Outcome.WARNING));
        assertFalse(pair.record(next, FireControl.Outcome.END));
        assertFalse(pair.record(next, FireControl.outcome(TaczGunAdapter.Shot.COOL_DOWN, 1, 9)));
        assertTrue(pair.record(next, FireControl.Outcome.SHOT));
        assertFalse(pair.record(next, FireControl.Outcome.SHOT));
        assertNull(walk(110));
        var third = pair.offer(BASE, EYE, 46, TARGET, REPORT, 110, () -> RIFLE, p -> true);
        assertTrue(pair.record(third, FireControl.Outcome.LAST_SHOT));
        assertFalse(pair.due(RIFLE, 125));
        assertTrue(pair.due(RIFLE, 126));
    }

    @Test void runTurningOrOnlyPretendingToWalkNeverPasses() {
        for (var stride : new CoveringFire.Stride[]{new CoveringFire.Stride(RUN, false, true, STEP.from(), FEET),
                new CoveringFire.Stride(WALK, true, true, STEP.from(), FEET),
                new CoveringFire.Stride(WALK, false, false, STEP.from(), FEET),
                new CoveringFire.Stride(WALK, false, true, FEET, FEET),
                new CoveringFire.Stride(WALK, false, true, FEET, STEP.from()),
                new CoveringFire.Stride(WALK, false, true, FEET.add(1, 0, 0), FEET)}) {
            assertNull(pair.walking(rifle(24, true, true, true, false), stride, EYE, 42, TARGET, REPORT, 100,
                    () -> MG, p -> true));
        }
    }

    @Test void emptyReloadWoundCooldownAndFormalOwnershipAllVetoBeforeRaycast() {
        for (var gun : new CoveringFire.Gun[]{rifle(0, true, true, true, false), rifle(24, true, true, true, true),
                rifle(24, true, false, true, false), rifle(24, true, true, false, false),
                rifle(24, false, true, true, false), BASE}) {
            assertNull(pair.walking(gun, STEP, EYE, 42, TARGET, REPORT, 100, () -> MG, p -> fail("no ray")));
        }
    }

    @Test void aClueOrWrongTargetOrNoPartnerIsNotCover() {
        var gun = rifle(24, true, true, true, false);
        assertNull(pair.walking(gun, STEP, EYE, 42, TARGET, null, 100, () -> MG, p -> true));
        assertNull(pair.walking(gun, STEP, EYE, 42, MG, REPORT, 100, () -> MG, p -> true));
        assertNull(walk(99));
        assertNull(walk(121));
        assertNull(pair.walking(gun, STEP, EYE, 42, TARGET, REPORT, 100, () -> null, p -> true));
        assertNull(pair.walking(gun, STEP, EYE, 42, TARGET, REPORT, 100, () -> RIFLE, p -> true));
        assertNull(pair.walking(gun, STEP, EYE, 42, TARGET, REPORT, 100, () -> MG, p -> false));
        assertNull(pair.walking(gun, STEP, EYE.add(0, 0, -10), 42, TARGET, REPORT, 100, () -> MG, p -> true));
    }

    @Test void aFriendlyOnEitherTheVisualOrTheDispersedLaneCancelsTheShot() {
        Vec3 sample = POINT.add(3, 0, 0);
        for (var ally : new AABB[]{new AABB(1.7, 56, 78, 2.3, 58, 79), new AABB(3.2, 56, 78, 3.8, 58, 79)})
            assertFalse(FireControl.clearDirection(POINT, sample, ray -> !FireControl.crossesAlly(EYE, ray, ally)));
        assertTrue(FireControl.clearDirection(POINT, sample, ray -> true));
    }

    @Test @SuppressWarnings("unchecked") void onlyAnOwnedPairedLegCanWalkThroughItsOwnCooldown() throws Exception {
        var m = new Encounter.Member(RIFLE, Role.RIFLEMAN, 0);
        m.movement = WALK;
        m.needsDraw = false;
        m.reloadStarted = -1;
        m.nextShot = 107;
        var leg = new LeaderlessAdvance.Leg(TARGET, FEET, 100, MG);
        var travel = new LeaderlessAdvance();
        var legs = LeaderlessAdvance.class.getDeclaredField("legs");
        legs.setAccessible(true);
        ((Map<UUID, LeaderlessAdvance.Leg>) legs.get(travel)).put(RIFLE, leg);
        for (var entry : Map.of("goal", FEET, "mode", WALK, "transfer", leg).entrySet()) {
            var field = TerrainWalker.class.getDeclaredField(entry.getKey());
            field.setAccessible(true);
            field.set(m.terrain, entry.getValue());
        }
        assertEquals(RUN, new LeaderlessAdvance.Leg(TARGET, FEET, 100).gait());
        assertTrue(travel.anchoring(MG, TARGET, 105));
        assertFalse(travel.anchoring(RIFLE, TARGET, 105));
        assertTrue(travel.coolingWalk(m, TARGET, snapshot(23), 106));
        assertFalse(travel.continuingRun(m, TARGET, snapshot(23), 106));
        assertFalse(travel.coolingWalk(m, MG, snapshot(23), 106));
        assertFalse(travel.coolingWalk(m, TARGET, snapshot(0), 106));
        assertFalse(travel.anchoring(MG, TARGET, 124));
        assertFalse(travel.coolingWalk(m, TARGET, snapshot(23), 124));
        m.terrain.reset();
        assertFalse(travel.coolingWalk(m, TARGET, snapshot(23), 106));
    }
}
