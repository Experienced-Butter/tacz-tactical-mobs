package com.example.tacztactical;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(Tacztactical.MOD_ID)
public class Tacztactical {
    public static final String MOD_ID = "tacztactical";
    private static final Logger LOGGER = LogUtils.getLogger();

    public Tacztactical() {
        LOGGER.info("[{}] loaded", MOD_ID);
    }
}
