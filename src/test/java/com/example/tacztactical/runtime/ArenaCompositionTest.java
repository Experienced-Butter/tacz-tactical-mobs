package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.TacticalRoster;
import com.example.tacztactical.core.terrain.BattlefieldPlanner;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainSurface;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaCompositionTest {
    private static final BattleEnvironment OPEN_SITE = BattleEnvironment.of(OPEN);
    private static final BattleEnvironment CLOSE_SITE = BattleEnvironment.of(CLOSE);

    @Test void customListsAndCountsKeepAllExpertsEvenAtCloseRange() {
        var request = ArenaComposition.custom("sniper,Captain,SNIPER,machine_gunner:2,rifleman:7  CAPTAIN,ASSAULTER:11");
        var plan = request.resolve(CLOSE_SITE);
        assertEquals(12, request.size);
        assertEquals(plan.templates(), plan.roles());
        assertEquals(CAPTAIN, plan.roles().red().getFirst());
        assertEquals(2, Collections.frequency(plan.roles().red(), SNIPER));
        assertEquals(2, Collections.frequency(plan.roles().red(), MACHINE_GUNNER));
        assertEquals(11, Collections.frequency(plan.roles().blue(), ASSAULTER));
        assertTrue(plan.warning().contains("CLOSE"));
        assertTrue(request.resolve(OPEN_SITE).warning().isEmpty());
        assertTrue(ArenaComposition.summary(plan.roles().red()).contains("SNIPER:2"));
        assertEquals(List.of(CAPTAIN), ArenaComposition.custom("CAPTAIN captain:1").resolve(CLOSE_SITE).roles().red());
    }

    @Test void rejectsInvalidTeamsBeforeSiteSelection() {
        for (String input : List.of("", "CAPTAIN", "CAPTAIN CAPTAIN CAPTAIN", "CAPTAIN,SNIPER CAPTAIN",
                "CAPTAIN CAPTAIN,", "CAPTAIN, CAPTAIN", "CAPTAIN,,SNIPER CAPTAIN,SNIPER", "SNIPER CAPTAIN",
                "CAPTAIN,CAPTAIN CAPTAIN:2", "CAPTAIN,BOUNTY_HUNTER CAPTAIN,SNIPER", "CAPTAIN CAPTAIN:X",
                "CAPTAIN UNKNOWN", "CAPTAIN SNIPER:1:2", "CAPTAIN CAPTAIN:0", "CAPTAIN CAPTAIN:-1",
                "CAPTAIN,SNIPER:12 CAPTAIN,SNIPER:12", "CAPTAIN CAPTAIN:9999999999999999")) {
            var error = assertThrows(IllegalArgumentException.class, () -> ArenaComposition.custom(input), input);
            assertFalse(error.getMessage().isBlank());
        }
        assertThrows(IllegalArgumentException.class, () -> large(13));
        assertThrows(IllegalArgumentException.class, () -> large(0));
    }

    private ArenaComposition large(int n) {
        return ArenaComposition.large(FIRE_SUPPORT, OVERWATCH, 4, n, new Random(72));
    }

    @Test void autoUsesSeedAndMeasuredLaneRatherThanRewritingExplicitTeams() {
        var pair = large(12).resolve(OPEN_SITE).roles();
        assertEquals(pair, large(12).resolve(OPEN_SITE).roles());
        assertTrue(Collections.frequency(pair.red(), MACHINE_GUNNER) >= 2);
        assertTrue(Collections.frequency(pair.blue(), SNIPER) >= 2);
        for (var env : List.of(CLOSE_SITE, new BattleEnvironment(BROKEN, OPEN_SITE.metrics(), false))) {
            var filtered = large(12).resolve(env).roles();
            for (var team : List.of(filtered.red(), filtered.blue())) {
                assertFalse(team.contains(SNIPER));
                assertFalse(team.contains(MACHINE_GUNNER));
            }
        }
    }

    @Test void legacyKeepsTierClampingRandomOrderAndOldAdaptation() {
        for (int players : List.of(1, 4, 64)) for (int n : List.of(0, 7)) {
            var rng = new Random(45);
            var red = SquadDeployment.roles(OVERWATCH, players, n, null, rng);
            var blue = SquadDeployment.roles(FIRE_SUPPORT, players, n, null, rng);
            var request = ArenaComposition.legacy(OVERWATCH, FIRE_SUPPORT, players, n, new Random(45));
            var result = request.resolve(CLOSE_SITE);
            assertEquals(red.size(), request.size);
            assertTrue(request.size <= 7);
            assertEquals(TacticalRoster.adaptForLargeBattle(red, CLOSE_SITE), result.roles().red());
            assertEquals(TacticalRoster.adaptForLargeBattle(blue, CLOSE_SITE), result.roles().blue());
        }
    }

    @Test void bothSitesProvideEverySlotAndStillRejectExcludedGround() {
        int width = 73;
        var kinds = new TerrainMap.Kind[width * width];
        int[] heights = new int[kinds.length];
        var hard = new BitSet();
        Arrays.fill(kinds, TerrainMap.Kind.GROUND);
        Arrays.fill(heights, 64);
        for (int z = 1; z < width; z += 5) for (int x = 1; x < width; x += 5) {
            int i = z * width + x;
            kinds[i] = TerrainMap.Kind.BLOCKED;
            heights[i] = 71;
            hard.set(i);
        }
        var map = TerrainSurface.build(width, width, -50, 10, kinds, heights, hard);
        for (int n = 1; n <= 12; n++) {
            var request = large(n);
            var site = BattlefieldPlanner.plan(map, request.size).orElseThrow();
            var pair = request.resolve(BattleEnvironment.assess(map, site)).roles();
            assertEquals(n, site.red().size());
            assertEquals(n, site.blue().size());
            assertTrue(SquadDeployment.fits(true, pair.red().size(), site.red().size()));
            assertTrue(SquadDeployment.fits(true, pair.blue().size(), site.blue().size()));
            for (List<Role> team : List.of(pair.red(), pair.blue())) {
                assertEquals(CAPTAIN, team.getFirst());
                assertEquals(1, Collections.frequency(team, CAPTAIN));
            }
        }
        var excluded = new BitSet();
        excluded.set(0, kinds.length);
        assertTrue(BattlefieldPlanner.plan(map, 12, excluded).isEmpty());
    }

    @Test void brigadierParsesAllStartFormsAndKeepsLegacyLimit() {
        var commands = new CommandDispatcher<CommandSourceStack>();
        SquadCommands.register(commands);
        // Parse beneath the permission gate without constructing a live server or invoking handlers.
        var arena = new CommandDispatcher<CommandSourceStack>();
        arena.getRoot().addChild(commands.getRoot().getChild("tacztactical").getChild("arena"));
        String prefix = "arena start overwatch fire_support";
        for (String tail : List.of("", " 4", " 4 7", " large 64 12", " custom CAPTAIN,SNIPER:2 CAPTAIN,MACHINE_GUNNER:2")) {
            var result = arena.parse(prefix + tail, null);
            assertFalse(result.getReader().canRead(), tail);
            assertNotNull(result.getContext().getCommand(), tail);
        }
        for (String tail : List.of(" 4 8", " large 65 12", " large 4 13")) {
            assertTrue(arena.parse(prefix + tail, null).getReader().canRead(), tail);
        }
    }
}
