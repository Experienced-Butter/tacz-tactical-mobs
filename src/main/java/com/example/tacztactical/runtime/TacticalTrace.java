package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.CommandState;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

/** Server-thread only, owned by the overworld manager. One UTF-8 line per event, space-delimited
 * key=value tokens, '-' for absent values. No player identities, text or inventory contents.
 * tick is game time; day/time are the world's solar day and tick within it. Positions are x,y,z.
 * Squad/member codes identify AI only and match the six-digit IDs in ARENA_RESULT. */
final class TacticalTrace {
    private final StringBuilder pending = new StringBuilder();
    private boolean failed;

    static boolean enabled() {
        return !TacticalConfig.SPEC.isLoaded() || TacticalConfig.ENABLE_TACTICAL_TRACE.get();
    }

    static String code(UUID id) { return id == null ? "-" : id.toString().substring(0, 6); }

    private static String token(Object value) {
        if (value == null) return "-";
        if (value instanceof Vec3 v) return String.format(Locale.ROOT, "%.2f,%.2f,%.2f", v.x, v.y, v.z);
        if (value instanceof Double || value instanceof Float) return String.format(Locale.ROOT, "%.2f", value);
        String text = value.toString();
        if (text.isEmpty()) return "-";
        StringBuilder clean = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            clean.append(c == '=' || Character.isWhitespace(c) || Character.isISOControl(c) ? '_' : c);
        }
        return clean.toString();
    }

    static String line(long tick, long dayTime, String event, Encounter e, Encounter.Member m, Object... fields) {
        var text = new StringBuilder("tick=").append(tick).append(" day=").append(Math.floorDiv(dayTime, 24000))
                .append(" time=").append(Math.floorMod(dayTime, 24000)).append(" event=").append(token(event));
        if (e != null) text.append(" squad=").append(e.code()).append(" doctrine=").append(e.doctrine.id())
                .append(" arena=").append(e.arena).append(" state=").append(e.state);
        if (m != null) text.append(" member=").append(code(m.id)).append(" slot=").append(m.slot).append(" role=").append(m.role);
        for (int i = 0; i + 1 < fields.length; i += 2) text.append(' ').append(token(fields[i])).append('=').append(token(fields[i + 1]));
        return text.toString();
    }

    static void log(ServerLevel level, Encounter e, Encounter.Member m, String event, Object... fields) {
        if (!enabled()) return;
        TacticalTrace trace = SquadManager.get(level).trace;
        if (!trace.failed) trace.pending.append(line(level.getGameTime(), level.getDayTime(), event, e, m, fields)).append('\n');
    }

    /** Preserve the existing Locale.ROOT report and all field names without re-escaping its separators. */
    static void result(ServerLevel level, String report) {
        if (!enabled()) return;
        TacticalTrace trace = SquadManager.get(level).trace;
        if (!trace.failed) trace.pending.append(line(level.getGameTime(), level.getDayTime(), "ARENA_RESULT", null, null))
                .append(' ').append(report).append('\n');
    }

    static void commandClear(ServerLevel level, Encounter e, CommandState earlier, String reason) {
        if (earlier != null && e.command == null) log(level, e, null, "COMMAND_CLEAR", "earlier", earlier.type(), "reason", reason);
    }

    static void target(ServerLevel level, Encounter e, UUID previous, CommandState earlier, String reason) {
        if (e.target == null || e.target.equals(previous)) return;
        commandClear(level, e, earlier, "target_changed");
        log(level, e, null, "TARGET", "kind", e.targetKind, "rival", code(e.rival),
                "target", e.playerMode() ? "PLAYER" : code(e.target), "changed", previous != null, "reason", reason);
    }

    void flush(ServerLevel level) {
        if (!pending.isEmpty()) flush(level.getServer().getWorldPath(LevelResource.ROOT));
    }

    void flush(Path root) {
        if (pending.isEmpty()) return;
        try {
            Path dir = Files.createDirectories(root.resolve("tacztactical"));
            Files.writeString(dir.resolve("tactical-trace.log"), pending, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | SecurityException ex) {
            if (!failed) LogUtils.getLogger().warn("Disabling tactical trace for this world session: {}", ex.toString());
            failed = true;
        } finally {
            pending.setLength(0);
        }
    }
}
