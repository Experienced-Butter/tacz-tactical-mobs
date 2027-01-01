package com.example.tacztactical.client.animation;

import com.example.tacztactical.integration.animation.GunnerAnimation;
import com.example.tacztactical.network.GunnerAnimationPayload;
import com.example.tacztactical.runtime.OpenProne;
import com.mojang.logging.LogUtils;
import com.tacz.guns.api.item.IGun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.PillagerRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Pillager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Physical client only; packet delivery, expiry and rendering all run on the client thread. */
public final class ClientAnimationStore {
    private record Entry(GunnerAnimationPayload packet, long received) {}
    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();

    private ClientAnimationStore() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(ClientAnimationStore::renderers);
        NeoForge.EVENT_BUS.addListener(ClientAnimationStore::expire);
        NeoForge.EVENT_BUS.addListener(ClientAnimationStore::leave);
        NeoForge.EVENT_BUS.addListener(ClientAnimationStore::unload);
        NeoForge.EVENT_BUS.addListener(ClientAnimationStore::logout);
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        // The public API does not expose the previous factory. Prefer a conservative opt-out for
        // model overhaul stacks and an explicit escape hatch for unrecognised renderer conflicts.
        if (Boolean.getBoolean("tacztactical.disablePillagerRenderer")
                || ModList.get().isLoaded("entity_model_features") || ModList.get().isLoaded("epicfight")) {
            LogUtils.getLogger().info("Skipping tactical pillager renderer (compatibility mode)");
            return;
        }
        event.registerEntityRenderer(EntityType.PILLAGER, context -> {
            try {
                return new GunnerPillagerRenderer(context, ClientAnimationStore::pose);
            } catch (IllegalArgumentException | java.util.NoSuchElementException incompatibleModel) {
                LogUtils.getLogger().warn("Nonstandard pillager skeleton; retaining vanilla renderer", incompatibleModel);
                return new PillagerRenderer(context);
            }
        });
    }

    public static void receive(GunnerAnimationPayload packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location())
                || !(level.getEntity(packet.entityId()) instanceof Pillager mob)
                || !packet.entityUuid().equals(mob.getUUID()) || mob.isRemoved()) return;
        Entry old = ENTRIES.get(packet.entityUuid());
        if (old != null && packet.version() <= old.packet.version()) return;
        // Retain a short-lived version tombstone on removal, never the entity or a player reference.
        ENTRIES.put(packet.entityUuid(), new Entry(packet, level.getGameTime()));
        OpenProne.mirror(mob, packet.snapshot() != null && packet.snapshot().prone());
    }

    private static GunnerAnimation.Pose pose(Pillager mob, float partial) {
        Entry entry = ENTRIES.get(mob.getUUID());
        if (entry == null || entry.packet.snapshot() == null || entry.packet.entityId() != mob.getId()
                || !entry.packet.dimension().equals(mob.level().dimension().location())
                || IGun.getIGunOrNull(mob.getMainHandItem()) == null) return null;
        long elapsed = mob.level().getGameTime() - entry.received;
        if (elapsed < 0 || elapsed > 30) return GunnerAnimation.Pose.HOLD;
        // Anchor to receipt so a client's skewed game clock cannot suppress an entire short burst.
        var state = entry.packet.snapshot();
        return GunnerAnimation.sample(state, state.sentAt() + (double) elapsed + partial);
    }

    private static void expire(ClientTickEvent.Post event) {
        if (ENTRIES.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) { ENTRIES.clear(); return; }
        long now = level.getGameTime();
        ENTRIES.values().removeIf(e -> now < e.received || now - e.received > 40
                || !level.dimension().location().equals(e.packet.dimension()));
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel && event.getEntity() instanceof Pillager mob) {
            Entry e = ENTRIES.get(mob.getUUID());
            if (e != null && e.packet.entityId() == mob.getId()) ENTRIES.remove(mob.getUUID());
        }
    }

    private static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) ENTRIES.clear();
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { ENTRIES.clear(); }
}
