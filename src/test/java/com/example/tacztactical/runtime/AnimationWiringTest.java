package com.example.tacztactical.runtime;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.integration.animation.GunnerAnimation;
import com.example.tacztactical.integration.animation.GunnerAnimationServer;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.fml.LogicalSide;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AnimationWiringTest {
    private static PeekController controller(Purpose purpose, Side side) {
        var hide = new Foot(0, 64, 0);
        var member = new Member("a", Role.ASSAULTER, new Foot(0, 64, -2), purpose);
        var peek = new Peek(new Foot(side == Side.LEFT ? -1 : 1, 64, 0), side,
                Stance.STANDING, 1, Tradeoff.PRECISION);
        var assignment = new Assignment(member, new Candidate("wall", hide), Status.SAFE,
                purpose == Purpose.RELAY ? Optional.empty() : Optional.of(peek), Event.COVER_SELECT);
        return new PeekController(assignment, new UUID(0, 1), new Point(0, 65, 10), 0, OrderType.HOLD);
    }

    @Test
    void approachAndRelayHaveNeitherPhaseNorSide() {
        for (var purpose : Purpose.values()) {
            var controller = controller(purpose, Side.RIGHT);
            assertNull(controller.animationPhase());
            assertNull(controller.animationSide());
        }
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void onlyOutgoingAndExposedPhasesCarryTheAssignedSide(Side side) throws ReflectiveOperationException {
        var controller = controller(Purpose.STATION, side);
        // Seed immutable cycle snapshots without adding a state setter to the live controller.
        var field = PeekController.class.getDeclaredField("state");
        field.setAccessible(true);
        for (var phase : PeekCycle.Phase.values()) {
            var state = new PeekCycle.State(phase, 10, 8, -1, -1, PeekCycle.DEFAULT, 0);
            field.set(controller, state);
            assertEquals(phase, controller.animationPhase());
            assertEquals(switch (phase) {
                case PEEK_OUT, EXPOSED -> side;
                case HIDDEN, WITHDRAW -> null;
            }, controller.animationSide());
            assertSame(state, field.get(controller));
        }
    }

    @Test
    void postListenerReadsOnlyServerShootersAndOnlyOncePerEvent() {
        var bus = BusBuilder.builder().build();
        GunnerAnimationServer.register(bus);
        class Probe extends GunFirePostEvent {
            int reads;
            Probe(LogicalSide side) { super(null, null, side); }
            @Override public LivingEntity getShooter() { reads++; return null; }
        }
        var client = new Probe(LogicalSide.CLIENT);
        var server = new Probe(LogicalSide.SERVER);
        bus.post(client);
        bus.post(server);
        assertEquals(0, client.reads);
        assertEquals(1, server.reads);
    }

    @Test
    void sameTickPostsOnEitherSideOfTheAiUpdatePreserveHiddenBasePose() {
        var timeline = new GunnerAnimation();
        timeline.update(10, GunnerAnimation.Intent.HIDDEN, false, GunnerAnimation.Side.CENTER, false);
        timeline.shot(12);
        var ai = timeline.update(12, GunnerAnimation.Intent.HIDDEN, false, GunnerAnimation.Side.CENTER, false);
        assertEquals(1, ai.shots());
        var post = timeline.shot(12);
        assertEquals(2, post.shots());
        assertEquals(10, post.started());
        assertEquals(GunnerAnimation.Phase.AIM_BEHIND_COVER, post.phase());
        assertTrue(GunnerAnimation.sample(post, 12.5).recoil() > 0);
        assertEquals(0, GunnerAnimation.sample(post, 12.5).exposure());
        assertEquals(GunnerAnimation.Phase.AIM_BEHIND_COVER, GunnerAnimation.sample(post, 15).phase());
    }
}
