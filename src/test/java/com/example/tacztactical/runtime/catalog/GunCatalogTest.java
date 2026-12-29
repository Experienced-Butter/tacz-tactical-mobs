package com.example.tacztactical.runtime.catalog;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import static com.example.tacztactical.runtime.catalog.GunClass.*;
import static org.junit.jupiter.api.Assertions.*;

class GunCatalogTest {
    @Test
    void defaultPackHasSeventyDistinctIdsAndExpectedCategories() {
        Map<String, GunClass> guns = GunCatalog.builtIns();
        assertEquals(70, guns.size());
        Map<GunClass, Integer> counts = new EnumMap<>(GunClass.class);
        guns.forEach((id, type) -> {
            assertTrue(id.matches("tacz:[a-z0-9_]+"), id);
            assertNotNull(type, id);
            assertEquals(type, GunCatalog.classify(id), id);
            assertEquals(type == UNKNOWN ? MID : type, GunCatalog.classifyOrMid(id), id);
            counts.merge(type, 1, Integer::sum);
        });
        assertEquals(Map.of(CLOSE, 28, MID, 21, SNIPER, 14, MACHINE_GUN, 5, UNKNOWN, 2), counts);
        assertEquals(UNKNOWN, guns.get("tacz:rpg7"));
        assertEquals(UNKNOWN, guns.get("tacz:m320"));
        assertEquals(SNIPER, guns.get("tacz:scar_mk20"));
        assertEquals(MID, guns.get("tacz:scar_h"));
        assertEquals(MACHINE_GUN, guns.get("tacz:rpk"));
        assertThrows(UnsupportedOperationException.class, () -> guns.remove("tacz:m249"));
    }

    @Test
    void rolesUseCorrectBuiltInGunsIncludingBothSkirmisherVariants() {
        checkRole("RIFLEMAN", MID, "tacz:m4a1");
        checkRole("ASSAULTER", CLOSE, "tacz:glock_17", "tacz:hk_mp5a5");
        checkRole("SHOTGUNNER", CLOSE, "tacz:m1014");
        checkRole("SNIPER", SNIPER, "tacz:m700");
        checkRole("MACHINE_GUNNER", MACHINE_GUN, "tacz:m249");
        checkRole("CAPTAIN", MID, "tacz:m4a1");
        checkRole("BOUNTY_HUNTER", SNIPER, "tacz:m700");
        assertEquals(GunCatalog.DEFAULT_SMG, GunCatalog.defaultsForRole(" assaulter ").get(1));
        assertThrows(UnsupportedOperationException.class, () -> GunCatalog.defaultsForRole("ASSAULTER").clear());
    }

    private static void checkRole(String role, GunClass type, String... ids) {
        List<String> actual = GunCatalog.defaultsForRole(role);
        assertEquals(List.of(ids), actual, role);
        assertEquals(ids[0], GunCatalog.defaultForRole(role), role);
        for (String id : actual) {
            assertEquals(type, GunCatalog.builtIns().get(id), role + ": " + id);
        }
    }

    @Test
    void unknownDoesNotBecomeASpecificThreatOrMatchAnotherNamespace() {
        for (String id : new String[]{null, "", " ", "m700", "other:m700", "tacz:modern_kinetic_gun",
                "tacz:missing", "tacz:M700", "tacz:m700 "}) {
            assertEquals(UNKNOWN, GunCatalog.classify(id), id);
            assertEquals(MID, GunCatalog.classifyOrMid(id), id);
        }
        for (String role : new String[]{null, "", " ", "UNRECOGNIZED"}) {
            assertEquals(GunCatalog.DEFAULT_RIFLE, GunCatalog.defaultForRole(role));
        }
    }

    @Test
    void sortedOptionalItemTagEntriesMatchEveryClassifiedGunExactlyOnce() throws IOException {
        // Compare to canonical generated JSON without a Minecraft or JSON library dependency.
        for (GunClass type : List.of(CLOSE, MID, SNIPER, MACHINE_GUN)) {
            String path = "/data/tacztactical/tags/item/gun_class/" + type.name().toLowerCase(Locale.ROOT) + ".json";
            String entries = GunCatalog.builtIns().entrySet().stream()
                    .filter(entry -> entry.getValue() == type)
                    .map(Map.Entry::getKey).sorted()
                    .map(id -> "{\"id\": \"" + id + "\", \"required\": false}")
                    .collect(Collectors.joining(","));
            try (InputStream input = GunCatalogTest.class.getResourceAsStream(path)) {
                assertNotNull(input, path);
                String actual = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines()
                        .map(String::strip).collect(Collectors.joining());
                assertEquals("{\"replace\": false,\"values\": [" + entries + "]}", actual, path);
            }
        }
    }
}
