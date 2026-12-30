package com.example.tacztactical.runtime;

import com.example.tacztactical.network.ObserverOverlayPayload;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-thread display snapshots for creative observers. Colour is a presentation key,
 * never an AI doctrine or authority. No state is persisted and nobody but the mod client renders it.
 */
final class ObserverOverlayBroadcaster {
    static final int INTERVAL_TICKS = 2;
    static final int MAX_DISTANCE = 192;
    static final int ARENA_RED = 0xFF5555, ARENA_BLUE = 0x5555FF;
    // Exact values of vanilla chat colours, so a client scoreboard team can reproduce the RGB outline.
    static final int[] NATURAL_COLORS = {0x55FFFF, 0xFFFF55, 0x55FF55, 0xFF55FF, 0xFFAA00,
            0xAAAAAA, 0x00AAAA, 0x00AA00, 0xAA00AA, 0xAA0000};
    private static final Map<UUID, Integer> COLORS = new HashMap<>();
    private static long sequence;
    private static boolean announced;
    private static boolean routeAnnounced;

    private ObserverOverlayBroadcaster() {}

    private record Sample(ObserverOverlayPayload.Member member, Vec3 at) {}

    static void tick(ServerLevel level, SquadManager manager, long now) {
        if (Math.floorMod(now, INTERVAL_TICKS) != 0) return;
        List<ServerPlayer> viewers = new ArrayList<>();
        for (ServerPlayer player : level.players())
            if (player.isAlive() && player.isCreative() && !player.isSpectator()) viewers.add(player);
        if (viewers.isEmpty()) return;

        var active = new HashSet<UUID>();
        for (Encounter e : manager.squads.values()) active.add(e.id);
        COLORS.keySet().removeIf(id -> !active.contains(id));
        UUID red = manager.arena.redSquad(), blue = manager.arena.blueSquad();
        if (red != null) COLORS.put(red, ARENA_RED);
        if (blue != null) COLORS.put(blue, ARENA_BLUE);
        Set<Integer> used = new HashSet<>(COLORS.values());
        var natural = manager.squads.values().stream().filter(e -> !e.arena)
                .sorted(Comparator.comparing(e -> e.id)).toList();
        for (Encounter e : natural) {
            if (COLORS.containsKey(e.id)) continue;
            int color = NATURAL_COLORS[0];
            for (int option : NATURAL_COLORS) if (!used.contains(option)) { color = option; break; }
            COLORS.put(e.id, color);
            used.add(color);
        }

        var samples = new ArrayList<Sample>();
        for (Encounter e : manager.squads.values()) {
            if (samples.size() >= ObserverOverlayPayload.MAX_MEMBERS) break;
            Integer color = COLORS.get(e.id);
            if (color == null) continue;
            for (Encounter.Member member : e.members.values()) {
                if (samples.size() >= ObserverOverlayPayload.MAX_MEMBERS) break;
                Pillager mob = SquadManager.loaded(level, e, member.id);
                if (mob == null) continue;
                List<Vec3> path = member.terrain.visualPath();
                if (path.isEmpty()) path = vanillaPath(mob);
                int count = Math.min(path.size(), ObserverOverlayPayload.MAX_POINTS);
                var points = new ArrayList<ObserverOverlayPayload.Point>(count);
                for (int i = 0; i < count; i++) {
                    Vec3 p = path.get(i);
                    points.add(new ObserverOverlayPayload.Point((float) p.x, (float) p.y, (float) p.z));
                }
                samples.add(new Sample(new ObserverOverlayPayload.Member(mob.getId(), mob.getUUID(), color, points),
                        mob.position()));
            }
        }
        ResourceLocation dimension = level.dimension().location();
        long version = ++sequence;
        for (ServerPlayer viewer : viewers) {
            if (!NetworkRegistry.hasChannel(viewer.connection, ObserverOverlayPayload.TYPE.id())) continue;
            double limit = (double) MAX_DISTANCE * MAX_DISTANCE;
            var visible = samples.stream().filter(s -> s.at.distanceToSqr(viewer.position()) <= limit)
                    .map(Sample::member).toList();
            PacketDistributor.sendToPlayer(viewer, new ObserverOverlayPayload(version, dimension, visible));
        }
        if (!announced) {
            announced = true;
            LogUtils.getLogger().info("Observer overlay streaming to {} creative viewer(s), {} tracked member(s).", viewers.size(), samples.size());
        }
        if (!routeAnnounced && samples.stream().anyMatch(s -> !s.member.path().isEmpty())) {
            routeAnnounced = true;
            long routed = samples.stream().filter(s -> !s.member.path().isEmpty()).count();
            int points = samples.stream().mapToInt(s -> s.member.path().size()).sum();
            LogUtils.getLogger().info("Observer route snapshots active: {} of {} tracked member(s), {} remaining points.", routed, samples.size(), points);
        }
    }

    /** Ordinary squads use vanilla navigation; arena route overlays normally take precedence. */
    private static List<Vec3> vanillaPath(Pillager mob) {
        Path path = mob.getNavigation().getPath();
        if (path == null || path.isDone()) return List.of();
        int next = Math.max(0, Math.min(path.getNextNodeIndex(), path.getNodeCount()));
        var points = new ArrayList<Vec3>(Math.max(0, path.getNodeCount() - next));
        for (int i = next; i < path.getNodeCount(); i++)
            points.add(Vec3.atBottomCenterOf(path.getNodePos(i)));
        return points;
    }
}
