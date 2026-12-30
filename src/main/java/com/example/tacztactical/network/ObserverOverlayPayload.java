package com.example.tacztactical.network;

import com.example.tacztactical.Tacztactical;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Complete creative-observer snapshot for one server tick. Display data only: no AI authority,
 * no camera control and no client-to-server counterpart. A member with an empty path keeps its
 * team outline while parked; a snapshot with no members removes all overlays.
 */
public record ObserverOverlayPayload(long sequence, ResourceLocation dimension, List<Member> members)
        implements CustomPacketPayload {
    public static final Type<ObserverOverlayPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(Tacztactical.MOD_ID, "observer_overlay"));
    public static final StreamCodec<FriendlyByteBuf, ObserverOverlayPayload> CODEC =
            StreamCodec.ofMember(ObserverOverlayPayload::write, ObserverOverlayPayload::read);
    public static final int MAX_DIMENSION_LENGTH = 256, MAX_MEMBERS = 128, MAX_POINTS = 512;

    public ObserverOverlayPayload {
        Objects.requireNonNull(dimension, "dimension");
        members = List.copyOf(Objects.requireNonNull(members, "members"));
        if (sequence <= 0 || members.size() > MAX_MEMBERS) throw new IllegalArgumentException("Invalid observer snapshot");
    }

    public record Point(float x, float y, float z) {
        public Point {
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) throw new IllegalArgumentException("Non-finite route point");
        }
    }

    public record Member(int entityId, UUID uuid, int color, List<Point> path) {
        public Member {
            Objects.requireNonNull(uuid, "uuid");
            path = List.copyOf(Objects.requireNonNull(path, "path"));
            if (entityId < 0 || color < 0 || color > 0xFFFFFF || path.size() > MAX_POINTS)
                throw new IllegalArgumentException("Invalid observer member");
        }
    }

    @Override public Type<ObserverOverlayPayload> type() { return TYPE; }

    private void write(FriendlyByteBuf buf) {
        buf.writeLong(sequence);
        buf.writeUtf(dimension.toString(), MAX_DIMENSION_LENGTH);
        buf.writeVarInt(members.size());
        for (Member member : members) {
            buf.writeVarInt(member.entityId);
            buf.writeUUID(member.uuid);
            buf.writeInt(member.color);
            buf.writeVarInt(member.path.size());
            for (Point p : member.path) {
                buf.writeFloat(p.x);
                buf.writeFloat(p.y);
                buf.writeFloat(p.z);
            }
        }
    }

    private static ObserverOverlayPayload read(FriendlyByteBuf buf) {
        try {
            long sequence = buf.readLong();
            String key = buf.readUtf(MAX_DIMENSION_LENGTH);
            ResourceLocation dimension = ResourceLocation.tryParse(key);
            if (sequence <= 0 || dimension == null || !dimension.toString().equals(key)) throw invalid();
            int count = buf.readVarInt();
            if (count < 0 || count > MAX_MEMBERS) throw invalid();
            var members = new java.util.ArrayList<Member>(count);
            for (int i = 0; i < count; i++) {
                int entityId = buf.readVarInt();
                UUID uuid = buf.readUUID();
                int color = buf.readInt();
                int points = buf.readVarInt();
                if (entityId < 0 || color < 0 || color > 0xFFFFFF || points < 0 || points > MAX_POINTS) throw invalid();
                var path = new java.util.ArrayList<Point>(points);
                for (int k = 0; k < points; k++) {
                    float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat();
                    if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) throw invalid();
                    path.add(new Point(x, y, z));
                }
                members.add(new Member(entityId, uuid, color, path));
            }
            if (buf.readableBytes() != 0) throw invalid();
            return new ObserverOverlayPayload(sequence, dimension, members);
        } catch (io.netty.handler.codec.DecoderException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw invalid();
        }
    }

    private static DecoderException invalid() { return new DecoderException("Invalid observer overlay snapshot"); }
}
