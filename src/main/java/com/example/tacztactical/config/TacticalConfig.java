package com.example.tacztactical.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Read the values from the server scheduler after the world config has loaded. */
public final class TacticalConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLE_TACTICAL_AI;
    public static final ModConfigSpec.IntValue MAX_ACTIVE_GUNNERS;
    public static final ModConfigSpec.IntValue NETHER_WAIT_TICKS;
    public static final ModConfigSpec.BooleanValue ENABLE_NOTIFICATIONS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        ENABLE_TACTICAL_AI = builder.comment("Enable tactical AI for designated squad members.")
                .define("enableTacticalAI", true);
        MAX_ACTIVE_GUNNERS = builder.comment("Maximum gunners running tactical AI at once per server level.")
                .defineInRange("maxActiveGunners", 8, 1, 64);
        NETHER_WAIT_TICKS = builder.comment("Ticks to wait for a target to return from the Nether (20 ticks per second).")
                .defineInRange("netherWaitTicks", 200, 1, 72_000);
        ENABLE_NOTIFICATIONS = builder.comment("Send squad event notifications to encounter participants.")
                .define("enableNotifications", true);
        SPEC = builder.build();
    }

    private TacticalConfig() {}
}
