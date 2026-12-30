package com.example.tacztactical;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.client.animation.ClientAnimationStore;
import com.example.tacztactical.client.animation.ClientObserverOverlay;
import com.example.tacztactical.integration.animation.GunnerAnimationServer;
import com.example.tacztactical.network.GunnerAnimationPayload;
import com.example.tacztactical.network.ObserverOverlayPayload;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

@Mod(Tacztactical.MOD_ID)
public class Tacztactical {
    public static final String MOD_ID = "tacztactical";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Tacztactical(ModContainer container, IEventBus modBus) {
        container.registerConfig(ModConfig.Type.SERVER, TacticalConfig.SPEC);
        modBus.addListener(Tacztactical::registerPayloads);
        GunnerAnimationServer.register(NeoForge.EVENT_BUS);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientAnimationStore.register(modBus);
            ClientObserverOverlay.register();
        }
        LOGGER.info("[{}] loaded", MOD_ID);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // NeoForge's default MAIN handler executes on the game thread. There is no C2S counterpart.
        event.registrar("1").optional().playToClient(GunnerAnimationPayload.TYPE, GunnerAnimationPayload.CODEC,
                (payload, context) -> {
                    if (FMLEnvironment.dist == Dist.CLIENT && context.flow().isClientbound()) {
                        ClientAnimationStore.receive(payload);
                    }
                });
        event.registrar("1").optional().playToClient(ObserverOverlayPayload.TYPE, ObserverOverlayPayload.CODEC,
                (payload, context) -> {
                    if (FMLEnvironment.dist == Dist.CLIENT && context.flow().isClientbound()) {
                        ClientObserverOverlay.receive(payload);
                    }
                });
    }
}
