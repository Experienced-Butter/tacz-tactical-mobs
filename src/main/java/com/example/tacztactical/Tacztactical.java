package com.example.tacztactical;

import com.example.tacztactical.config.TacticalConfig;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(Tacztactical.MOD_ID)
public class Tacztactical {
    public static final String MOD_ID = "tacztactical";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Tacztactical(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, TacticalConfig.SPEC);
        LOGGER.info("[{}] loaded", MOD_ID);
    }
}
