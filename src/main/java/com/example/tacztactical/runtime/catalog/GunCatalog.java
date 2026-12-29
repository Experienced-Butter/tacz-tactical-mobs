package com.example.tacztactical.runtime.catalog;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * TaCZ 1.2.0-hotfix2 default gun pack, keyed by the gun ID on a stack, NOT
 * the shared Minecraft item ID (tacz:modern_kinetic_gun). Item tags cannot
 * distinguish those stacks and are only an extension point for separate items.
 */
public final class GunCatalog {
    public static final String DEFAULT_RIFLE = "tacz:m4a1";
    public static final String DEFAULT_PISTOL = "tacz:glock_17";
    public static final String DEFAULT_SMG = "tacz:hk_mp5a5";
    public static final String DEFAULT_SHOTGUN = "tacz:m1014";
    public static final String DEFAULT_SNIPER = "tacz:m700";
    public static final String DEFAULT_MACHINE_GUN = "tacz:m249";

    private static final Map<String, GunClass> BUILT_INS = buildCatalog();
    private static final Map<String, List<String>> DEFAULTS = Map.of(
            "RIFLEMAN", List.of(DEFAULT_RIFLE),
            "ASSAULTER", List.of(DEFAULT_PISTOL, DEFAULT_SMG),
            "SHOTGUNNER", List.of(DEFAULT_SHOTGUN),
            "SNIPER", List.of(DEFAULT_SNIPER),
            "MACHINE_GUNNER", List.of(DEFAULT_MACHINE_GUN),
            "CAPTAIN", List.of(DEFAULT_RIFLE),
            "BOUNTY_HUNTER", List.of(DEFAULT_SNIPER));

    private GunCatalog() {}

    /** Includes the two launchers present in the pack but outside the four tactical classes. */
    public static Map<String, GunClass> builtIns() {
        return BUILT_INS;
    }

    /** Exact namespaced match; never infer a type from an unfamiliar pack's ID or display name. */
    public static GunClass classify(String gunId) {
        return gunId == null ? GunClass.UNKNOWN : BUILT_INS.getOrDefault(gunId, GunClass.UNKNOWN);
    }

    public static GunClass classifyOrMid(String gunId) {
        GunClass result = classify(gunId);
        return result == GunClass.UNKNOWN ? GunClass.MID : result;
    }

    /** Accepts role enum names. Unknown roles use the basic rifleman loadout. */
    public static List<String> defaultsForRole(String role) {
        String key = role == null ? "" : role.strip().toUpperCase(Locale.ROOT);
        return DEFAULTS.getOrDefault(key, DEFAULTS.get("RIFLEMAN"));
    }

    /** Picks the lower-threat pistol for an assaulter unless another variant is requested. */
    public static String defaultForRole(String role) {
        return defaultsForRole(role).getFirst();
    }

    // Source: assets/tacz/custom/tacz_default_gun/data/tacz/index/guns/*.json, grouped by type.
    private static Map<String, GunClass> buildCatalog() {
        Map<String, GunClass> guns = new HashMap<>();
        // pistol, smg and shotgun
        add(guns, GunClass.CLOSE, "tacz:b93r", "tacz:cz75", "tacz:deagle", "tacz:deagle_golden",
                DEFAULT_PISTOL, "tacz:hk_mk23", "tacz:lonetrail", "tacz:m1911", "tacz:m9a4", "tacz:p320",
                "tacz:rhino357", "tacz:taurus500", "tacz:taurus943", "tacz:tec_9", "tacz:timeless50");
        add(guns, GunClass.CLOSE, DEFAULT_SMG, "tacz:hk_mp7a1", "tacz:p90", "tacz:ump45", "tacz:uzi",
                "tacz:vector45");
        add(guns, GunClass.CLOSE, "tacz:aa12", "tacz:db_long", "tacz:db_short", DEFAULT_SHOTGUN,
                "tacz:m1897", "tacz:m870", "tacz:spas_12");
        // rifle, including battle rifles
        add(guns, GunClass.MID, "tacz:ak12", "tacz:ak47", "tacz:ak74m", "tacz:aug", "tacz:fn_fal",
                "tacz:g36k", "tacz:hcar", "tacz:hk416d", "tacz:hk_g3", "tacz:m16a1", "tacz:m16a4",
                DEFAULT_RIFLE, "tacz:mcx_spear_lt", "tacz:mk18", "tacz:qbz_191", "tacz:qbz_95",
                "tacz:qr_24", "tacz:scar_h", "tacz:scar_l", "tacz:type_81", "tacz:urgi");
        // sniper and dmr (including the pack's lever-action M1866)
        add(guns, GunClass.SNIPER, "tacz:ai_awp", "tacz:hm50b", "tacz:kar98", "tacz:m107", DEFAULT_SNIPER,
                "tacz:m95", "tacz:mrad", "tacz:springfield1873", "tacz:svd");
        add(guns, GunClass.SNIPER, "tacz:m1866", "tacz:mk14", "tacz:scar_mk20", "tacz:sks_tactical",
                "tacz:spr15hb");
        // mg includes the magazine-fed RPK as well as belt-fed and rotary guns.
        add(guns, GunClass.MACHINE_GUN, "tacz:fn_evolys", DEFAULT_MACHINE_GUN, "tacz:minigun",
                "tacz:pkm", "tacz:rpk");
        add(guns, GunClass.UNKNOWN, "tacz:m320", "tacz:rpg7");
        return Map.copyOf(guns);
    }

    private static void add(Map<String, GunClass> guns, GunClass type, String... ids) {
        for (String id : ids) {
            if (guns.putIfAbsent(id, type) != null) {
                throw new IllegalStateException("Duplicate built-in gun ID: " + id);
            }
        }
    }
}
