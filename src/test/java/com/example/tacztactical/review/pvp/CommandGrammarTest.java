package com.example.tacztactical.review.pvp;

import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Parse the registered subcommands only, without executing callbacks or claiming to test OP permissions. */
class CommandGrammarTest {
    private static CommandDispatcher<CommandSourceStack> grammar(int registrations) throws Exception {
        var register = Class.forName("com.example.tacztactical.runtime.SquadCommands")
                .getDeclaredMethod("register", CommandDispatcher.class);
        register.setAccessible(true);
        var original = new CommandDispatcher<CommandSourceStack>();
        for (int i = 0; i < registrations; i++) register.invoke(null, original);
        // The top-level requirement needs a live CommandSourceStack. Use the original child nodes verbatim.
        var grammar = new CommandDispatcher<CommandSourceStack>();
        original.getRoot().getChild("tacztactical").getChildren().forEach(grammar.getRoot()::addChild);
        return grammar;
    }

    private static CommandContext<CommandSourceStack> parsed(CommandDispatcher<CommandSourceStack> grammar, String text) {
        var result = grammar.parse(text, null);
        assertFalse(result.getReader().canRead(), text);
        assertNotNull(result.getContext().getCommand(), text);
        return result.getContext().build(text);
    }

    @Test void redBlueAndOptionalSizeParametersAreNotSwapped() throws Exception {
        var grammar = grammar(1);
        for (var red : TacticalDoctrine.values()) for (var blue : TacticalDoctrine.values()) {
            var text = "arena start " + red.id() + " " + blue.id();
            parsed(grammar, text);
            parsed(grammar, text + " 1");
            var full = parsed(grammar, text + " 64 7");
            assertEquals(red.id(), full.getArgument("redDoctrine", String.class));
            assertEquals(blue.id(), full.getArgument("blueDoctrine", String.class));
            assertEquals(64, full.getArgument("players", Integer.class).intValue());
            assertEquals(7, full.getArgument("requestedSize", Integer.class).intValue());
        }
    }

    @Test void noPartialCommandOrTrailingTokenIsMistakenForACompleteMatch() throws Exception {
        var grammar = grammar(1);
        for (var text : List.of("arena start", "arena start assault", "arena stop now", "arena result more",
                "arena start assault overwatch 0", "arena start assault overwatch 65",
                "arena start assault overwatch 4 0", "arena start assault overwatch 4 8",
                "squad spawn 0", "squad spawn 65", "squad spawn 4 8", "squad spawn 4 assault 5")) {
            var result = grammar.parse(text, null);
            assertTrue(result.getReader().canRead() || result.getContext().getCommand() == null, text);
        }
    }

    @Test void specialistLiteralsWinOverTheCompetingFreeWordAfterSize() throws Exception {
        var grammar = grammar(2);
        for (String specialist : List.of("captain", "machine_gunner", "sniper")) {
            var base = "squad spawn 4 5 " + specialist;
            var legacy = parsed(grammar, base);
            assertEquals(specialist, legacy.getNodes().getLast().getNode().getName());
            assertThrows(IllegalArgumentException.class, () -> legacy.getArgument("doctrine", String.class));
            var explicit = parsed(grammar, base + " fire_support");
            assertEquals("fire_support", explicit.getArgument("doctrine", String.class));
        }
    }

    @Test void independentReloadTreesAndRepeatedRegistrationParseTheSameEndpoints() throws Exception {
        var old = grammar(2);
        var fresh = grammar(1);
        for (String text : List.of("squad spawn", "squad spawn 4", "squad spawn 4 5", "squad spawn 4 assault",
                "squad spawn 4 5 assault", "squad list", "squad clear", "bounty spawn", "debug state",
                "arena stop", "arena status", "arena result", "arena start overwatch assault 4 5")) {
            var before = parsed(old, text).getNodes();
            var after = parsed(fresh, text).getNodes();
            assertEquals(before.stream().map(n -> n.getNode().getName()).toList(),
                    after.stream().map(n -> n.getNode().getName()).toList(), text);
            assertNotSame(before.getLast().getNode(), after.getLast().getNode());
        }
    }
}
