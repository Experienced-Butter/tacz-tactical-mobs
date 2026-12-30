package com.example.tacztactical.client.animation;

import com.example.tacztactical.network.ObserverOverlayPayload;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.ArrayList;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

/**
 * Creative-observer presentation only. Server snapshots carry team RGB and already-planned
 * world paths; this client uses vanilla glowing/scoreboard colours for silhouettes and an
 * always-visible world-space polyline for routes. No packet changes movement or weapon state.
 */
public final class ClientObserverOverlay {
    private static final String TEAM_PREFIX = "ttobs";
    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();
    private static final Map<UUID, GlowState> GLOWING = new HashMap<>();
    private static final Set<String> OWN_TEAMS = new HashSet<>();
    private static ResourceLocation dimension;
    private static long sequence;
    private static boolean fresh;
    private static boolean announced;
    private static boolean routeAnnounced;
    private static boolean glowAnnounced;
    private static final Method SET_SHARED_FLAG = sharedFlagSetter();

    private record Entry(int entityId, UUID uuid, int color, List<ObserverOverlayPayload.Point> path) {}
    private record GlowState(int entityId, boolean originalGlow, String originalTeam, int color) {}

    // Vanilla's line shader/vertex format, without depth testing or depth writes. This keeps
    // the observer's tactical wires readable through foliage and walls, unlike gameplay vision.
    private static final RenderType ROUTE_LINES = RenderType.create("tacztactical_observer_routes",
            DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                    .setLineState(new RenderStateShard.LineStateShard(OptionalDouble.of(3.5)))
                    .setLayeringState(RenderStateShard.VIEW_OFFSET_Z_LAYERING)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setOutputState(RenderStateShard.ITEM_ENTITY_TARGET)
                    .setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));

    private ClientObserverOverlay() {}

    private static Method sharedFlagSetter() {
        try {
            Method method = net.minecraft.world.entity.Entity.class.getDeclaredMethod("setSharedFlag", int.class, boolean.class);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot access the client entity shared-flag setter", ex);
        }
    }

    /**
     * Entity#setGlowingTag is a server-side writer: on a client it reads the old synced flag
     * back into setSharedFlag, so it cannot turn a local outline on (or off). Write flag 6
     * through the same shared-flag setter the server sync uses; this is local attachment data.
     */
    private static void setClientGlowing(net.minecraft.world.entity.Entity entity, boolean glowing) {
        try {
            SET_SHARED_FLAG.invoke(entity, 6, glowing);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot update the local observer outline flag", ex);
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientObserverOverlay::tick);
        NeoForge.EVENT_BUS.addListener(ClientObserverOverlay::render);
        NeoForge.EVENT_BUS.addListener(ClientObserverOverlay::logout);
        NeoForge.EVENT_BUS.addListener(ClientObserverOverlay::unload);
    }

    /** Called by the optional play-to-client handler on the client thread. */
    public static void receive(ObserverOverlayPayload payload) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player == null || !client.player.isCreative()
                || !payload.dimension().equals(level.dimension().location())) return;
        if (fresh && payload.sequence() <= sequence) return;
        if (!fresh || !payload.dimension().equals(dimension)) restore(client, level);
        fresh = true;
        sequence = payload.sequence();
        dimension = payload.dimension();
        var next = new HashMap<UUID, Entry>();
        for (ObserverOverlayPayload.Member member : payload.members()) {
            // The wire is display data, never used to spawn an entity or grant visibility of one.
            next.put(member.uuid(), new Entry(member.entityId(), member.uuid(), member.color(), member.path()));
        }
        ENTRIES.clear();
        ENTRIES.putAll(next);
        if (!announced) {
            announced = true;
            int points = next.values().stream().mapToInt(e -> e.path.size()).sum();
            LogUtils.getLogger().info("Observer overlay active: {} members, {} route points, sequence {}.",
                    next.size(), points, payload.sequence());
        }
        int pointCount = next.values().stream().mapToInt(e -> e.path.size()).sum();
        if (!routeAnnounced && pointCount > 0) {
            routeAnnounced = true;
            long routed = next.values().stream().filter(e -> !e.path.isEmpty()).count();
            LogUtils.getLogger().info("Observer routes received: {} of {} members, {} points.", routed, next.size(), pointCount);
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) { forget(); return; }
        if (!client.player.isCreative() || ENTRIES.isEmpty() || !client.level.dimension().location().equals(dimension)) {
            restore(client, client.level);
            return;
        }
        Scoreboard board = client.level.getScoreboard();
        Set<UUID> active = new HashSet<>();
        for (Entry entry : ENTRIES.values()) {
            Entity raw = client.level.getEntity(entry.entityId);
            if (!(raw instanceof Pillager mob) || mob.isRemoved() || !entry.uuid.equals(mob.getUUID())) continue;
            active.add(entry.uuid);
            GlowState state = GLOWING.get(entry.uuid);
            if (state != null && (state.entityId != mob.getId() || state.color != entry.color)) {
                restoreOne(client.level, entry.uuid, state);
                GLOWING.remove(entry.uuid);
                state = null;
            }
            if (state == null) {
                PlayerTeam original = mob.getTeam();
                GLOWING.put(entry.uuid, new GlowState(mob.getId(), mob.isCurrentlyGlowing(),
                        original == null ? null : original.getName(), entry.color));
            }
            PlayerTeam team = teamFor(board, entry.color);
            if (mob.getTeam() != team) board.addPlayerToTeam(mob.getScoreboardName(), team);
            if (!mob.isCurrentlyGlowing()) setClientGlowing(mob, true);
        }
        var iterator = GLOWING.entrySet().iterator();
        while (iterator.hasNext()) {
            var tracked = iterator.next();
            if (active.contains(tracked.getKey())) continue;
            restoreOne(client.level, tracked.getKey(), tracked.getValue());
            iterator.remove();
        }
        if (!glowAnnounced && !GLOWING.isEmpty()) {
            glowAnnounced = true;
            LogUtils.getLogger().info("Observer colored glow active: {} outlined member(s).", GLOWING.size());
        }
        discardEmptyOwnTeams(board);
    }

    private static void restore(Minecraft client, ClientLevel level) {
        if (!GLOWING.isEmpty() && level != null) {
            for (var tracked : List.copyOf(GLOWING.entrySet())) restoreOne(level, tracked.getKey(), tracked.getValue());
            discardEmptyOwnTeams(level.getScoreboard());
        }
        GLOWING.clear();
        ENTRIES.clear();
        fresh = false;
        dimension = null;
    }

    private static void restoreOne(ClientLevel level, UUID uuid, GlowState state) {
        Entity raw = level.getEntity(state.entityId);
        if (!(raw instanceof Pillager mob) || !uuid.equals(mob.getUUID())) return;
        Scoreboard board = level.getScoreboard();
        PlayerTeam current = mob.getTeam();
        if (current != null && current.getName().startsWith(TEAM_PREFIX)) board.removePlayerFromTeam(mob.getScoreboardName());
        if (state.originalTeam != null) {
            PlayerTeam original = board.getPlayerTeam(state.originalTeam);
            if (original != null && !original.getName().startsWith(TEAM_PREFIX))
                board.addPlayerToTeam(mob.getScoreboardName(), original);
        }
        setClientGlowing(mob, state.originalGlow);
    }

    private static PlayerTeam teamFor(Scoreboard board, int rgb) {
        String name = TEAM_PREFIX + String.format("%06x", rgb & 0xFFFFFF);
        PlayerTeam team = board.getPlayerTeam(name);
        if (team != null) return team;
        team = board.addPlayerTeam(name);
        team.setColor(formatting(rgb));
        OWN_TEAMS.add(name);
        return team;
    }

    private static ChatFormatting formatting(int rgb) {
        for (ChatFormatting format : ChatFormatting.values()) {
            Integer value = format.getColor();
            if (format.isColor() && value != null && (value & 0xFFFFFF) == (rgb & 0xFFFFFF)) return format;
        }
        return ChatFormatting.WHITE;
    }

    private static void discardEmptyOwnTeams(Scoreboard board) {
        var iterator = OWN_TEAMS.iterator();
        while (iterator.hasNext()) {
            PlayerTeam team = board.getPlayerTeam(iterator.next());
            if (team != null && team.getPlayers().isEmpty()) {
                board.removePlayerTeam(team);
                iterator.remove();
            }
        }
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player == null || !client.player.isCreative() || ENTRIES.isEmpty()
                || !level.dimension().location().equals(dimension)) return;
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers = client.renderBuffers().bufferSource();
        VertexConsumer lines = null;
        for (Entry entry : ENTRIES.values()) {
            Entity raw = level.getEntity(entry.entityId);
            if (!(raw instanceof Pillager mob) || mob.isRemoved() || !entry.uuid.equals(mob.getUUID())) continue;
            if (lines == null) lines = buffers.getBuffer(ROUTE_LINES);
            int r = entry.color >> 16 & 0xFF, g = entry.color >> 8 & 0xFF, b = entry.color & 0xFF;
            Vec3 from = mob.getPosition(partial).add(0, 0.34, 0);
            for (var point : entry.path) {
                Vec3 to = new Vec3(point.x(), point.y() + 0.34, point.z());
                if (to.subtract(from).lengthSqr() > 1e-6) segment(lines, event.getPoseStack().last(), from, to, camera, r, g, b);
                from = to;
            }
            if (!entry.path.isEmpty()) {
                // Small three-axis destination tick: clearer than extra text over a firefight.
                var last = entry.path.getLast();
                Vec3 goal = new Vec3(last.x(), last.y() + 0.34, last.z());
                segment(lines, event.getPoseStack().last(), goal.add(-.22, 0, 0), goal.add(.22, 0, 0), camera, 255, 255, 255);
                segment(lines, event.getPoseStack().last(), goal.add(0, -.22, 0), goal.add(0, .22, 0), camera, 255, 255, 255);
                segment(lines, event.getPoseStack().last(), goal.add(0, 0, -.22), goal.add(0, 0, .22), camera, 255, 255, 255);
            }
        }
        if (lines != null) buffers.endBatch(ROUTE_LINES);
    }

    private static void segment(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 end, Vec3 camera, int r, int g, int b) {
        float ax = (float) (a.x - camera.x), ay = (float) (a.y - camera.y), az = (float) (a.z - camera.z);
        float bx = (float) (end.x - camera.x), by = (float) (end.y - camera.y), bz = (float) (end.z - camera.z);
        float nx = az - bz, ny = bx - ax, nz = ay - by;
        float norm = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (norm > 1e-6f) { nx /= norm; ny /= norm; nz /= norm; } else { nx = 0; ny = 1; nz = 0; }
        out.addVertex(pose, ax, ay, az).setColor(r, g, b, 255).setNormal(pose, nx, ny, nz);
        out.addVertex(pose, bx, by, bz).setColor(r, g, b, 255).setNormal(pose, nx, ny, nz);
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { forget(); }
    private static void unload(LevelEvent.Unload event) { if (event.getLevel() instanceof ClientLevel) forget(); }
    private static void forget() {
        GLOWING.clear();
        ENTRIES.clear();
        OWN_TEAMS.clear();
        fresh = false;
        dimension = null;
        sequence = 0;
        announced = false;
        routeAnnounced = false;
        glowAnnounced = false;
    }
}
