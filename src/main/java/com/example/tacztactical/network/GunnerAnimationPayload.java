package com.example.tacztactical.network;

import com.example.tacztactical.Tacztactical;
import com.example.tacztactical.integration.animation.GunnerAnimation.Phase;
import com.example.tacztactical.integration.animation.GunnerAnimation.Side;
import com.example.tacztactical.integration.animation.GunnerAnimation.Snapshot;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Complete visual state, never a command. A null snapshot is an explicit restore-to-vanilla. */
public record GunnerAnimationPayload(int entityId, UUID entityUuid, ResourceLocation dimension, long version,
                                     Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<GunnerAnimationPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Tacztactical.MOD_ID, "gunner_animation"));
    public static final StreamCodec<FriendlyByteBuf, GunnerAnimationPayload> CODEC =
            StreamCodec.ofMember(GunnerAnimationPayload::write, GunnerAnimationPayload::read);
    public static final int MAX_DIMENSION_LENGTH = 256;
    // Stable v1 wire IDs. FIRE/RECOIL are sampled from shotTick, not sent as base phases.
    private static final Phase[] PHASES = {Phase.IDLE, Phase.AIM_BEHIND_COVER, Phase.PEEK_STAND,
            Phase.PEEK_PRONE, Phase.CONFIRM, Phase.WITHDRAW, Phase.RELOAD};
    private static final Side[] SIDES = {Side.CENTER, Side.LEFT, Side.RIGHT};

    @Override public Type<GunnerAnimationPayload> type() { return TYPE; }

    private static <T> int id(T[] table, T value) {
        for (int i = 0; i < table.length; i++) if (table[i] == value) return i;
        throw new IllegalArgumentException("Not a wire animation id: " + value);
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUtf(dimension.toString(), MAX_DIMENSION_LENGTH);
        buf.writeInt(entityId);
        buf.writeUUID(entityUuid);
        buf.writeLong(version);
        buf.writeBoolean(snapshot != null);
        if (snapshot == null) return;
        buf.writeByte(id(PHASES, snapshot.phase()));
        buf.writeByte(id(SIDES, snapshot.side()));
        buf.writeBoolean(snapshot.prone());
        buf.writeLong(snapshot.started());
        buf.writeFloat(snapshot.initialExposure());
        buf.writeFloat(snapshot.initialAim());
        buf.writeLong(snapshot.shotTick());
        buf.writeLong(snapshot.shots());
        buf.writeLong(snapshot.sentAt());
    }

    private static GunnerAnimationPayload read(FriendlyByteBuf buf) {
        if (buf.readableBytes() > MAX_DIMENSION_LENGTH + 74) throw invalid();
        String key = buf.readUtf(MAX_DIMENSION_LENGTH);
        ResourceLocation dimension = ResourceLocation.tryParse(key);
        if (dimension == null || !dimension.toString().equals(key) || buf.readableBytes() < 29) throw invalid();
        int entityId = buf.readInt();
        UUID uuid = buf.readUUID();
        long version = buf.readLong();
        int present = buf.readUnsignedByte();
        if (version <= 0 || present > 1 || buf.readableBytes() != present * 43) throw invalid();
        if (present == 0) return new GunnerAnimationPayload(entityId, uuid, dimension, version, null);
        int phase = buf.readUnsignedByte(), side = buf.readUnsignedByte(), prone = buf.readUnsignedByte();
        if (phase >= PHASES.length || side >= SIDES.length || prone > 1) throw invalid();
        long started = buf.readLong();
        float exposure = buf.readFloat(), aim = buf.readFloat();
        long fired = buf.readLong(), shots = buf.readLong(), sent = buf.readLong();
        if (started < 0 || started > sent || !(exposure >= 0 && exposure <= 1 && aim >= 0 && aim <= 1)
                || (shots == 0 ? fired != -1 : shots < 0 || fired < 0 || fired > sent)
                || (PHASES[phase] == Phase.PEEK_PRONE && prone == 0)
                || (PHASES[phase] == Phase.PEEK_STAND && prone == 1)) throw invalid();
        return new GunnerAnimationPayload(entityId, uuid, dimension, version, new Snapshot(PHASES[phase],
                started, prone == 1, SIDES[side], exposure, aim, fired, shots, sent));
    }

    private static DecoderException invalid() { return new DecoderException("Invalid gunner animation v1"); }
}
