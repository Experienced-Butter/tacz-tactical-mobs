package com.example.tacztactical.network;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ObserverOverlayPayloadTest {
    @Test void snapshotsRoundTripTeamsAndEveryRoutePoint() {
        var red = new UUID(1, 2);
        var blue = new UUID(3, 4);
        var payload = new ObserverOverlayPayload(42, net.minecraft.resources.ResourceLocation.withDefaultNamespace("overworld"),
                List.of(new ObserverOverlayPayload.Member(7, red, 0xFF5555, List.of(
                                new ObserverOverlayPayload.Point(1.5f, 64, -2.25f),
                                new ObserverOverlayPayload.Point(2.5f, 64, -1.25f))),
                        new ObserverOverlayPayload.Member(8, blue, 0x5555FF, List.of())));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        ObserverOverlayPayload.CODEC.encode(buffer, payload);
        assertEquals(payload, ObserverOverlayPayload.CODEC.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }

    @Test void emptySnapshotCanClearAnObserverAndMalformedWireIsRejected() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        var empty = new ObserverOverlayPayload(1, net.minecraft.resources.ResourceLocation.withDefaultNamespace("overworld"), List.of());
        ObserverOverlayPayload.CODEC.encode(buffer, empty);
        assertEquals(empty, ObserverOverlayPayload.CODEC.decode(buffer));
        var broken = new FriendlyByteBuf(Unpooled.buffer());
        broken.writeLong(1);
        broken.writeUtf("minecraft:overworld");
        broken.writeVarInt(1);
        assertThrows(DecoderException.class, () -> ObserverOverlayPayload.CODEC.decode(broken));
        assertThrows(IllegalArgumentException.class, () -> new ObserverOverlayPayload.Member(1, new UUID(1, 1), 0x1000000, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ObserverOverlayPayload.Point(Float.NaN, 1, 1));
    }
}
