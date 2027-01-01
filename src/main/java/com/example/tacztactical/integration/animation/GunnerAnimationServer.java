package com.example.tacztactical.integration.animation;

import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.integration.animation.GunnerAnimation.Intent;
import com.example.tacztactical.integration.animation.GunnerAnimation.Side;
import com.example.tacztactical.integration.animation.GunnerAnimation.Snapshot;
import com.example.tacztactical.network.GunnerAnimationPayload;
import com.example.tacztactical.runtime.OpenProne;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.item.IGun;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server thread only. No persistent world/entity references, AI authority or client classes. */
public final class GunnerAnimationServer {
    private static final String MARKER = "tacztactical.squad";
    private static final Map<UUID, Track> TRACKS = new HashMap<>();
    private static long version;

    private GunnerAnimationServer() {}

    private static final class Track {
        final int id;
        final UUID squad;
        final ResourceKey<Level> dimension;
        final GunnerAnimation timeline = new GunnerAnimation();
        PeekCycle.Phase cover;
        CoverTactics.Side side;
        Snapshot latest, sent;

        Track(Pillager mob, UUID squad) {
            id = mob.getId();
            dimension = mob.level().dimension();
            this.squad = squad;
        }

        boolean matches(ServerLevel level, Pillager mob) {
            return mob.level() == level && id == mob.getId() && dimension.equals(level.dimension());
        }
    }

    public static void register(IEventBus bus) {
        OpenProne.register(bus);
        bus.addListener(GunnerAnimationServer::firePost);
        bus.addListener(GunnerAnimationServer::start);
        bus.addListener(GunnerAnimationServer::stop);
        bus.addListener(GunnerAnimationServer::leave);
        bus.addListener(GunnerAnimationServer::expire);
        bus.addListener(GunnerAnimationServer::stopped);
    }

    /** Call after each AI tick using e.id and m.id. Retain the last explicit onPhaseChanged signal. */
    public static void tick(ServerLevel level, UUID squad, UUID member, Pillager mob, long now) {
        Track prior = TRACKS.get(member);
        boolean same = prior != null && prior.matches(level, mob) && prior.squad.equals(squad);
        tick(level, squad, member, mob, now, same ? prior.cover : null, same ? prior.side : null);
    }

    /** Preferred if the caller can supply the final cover state each tick. null = no active cover. */
    public static void tick(ServerLevel level, UUID squad, UUID member, Pillager mob, long now,
                            PeekCycle.Phase phase, CoverTactics.Side side) {
        if (mob.level() != level || !mob.getUUID().equals(member) || now < 0) return;
        if (!eligible(mob, squad) || level.dimension().location().toString().length()
                > GunnerAnimationPayload.MAX_DIMENSION_LENGTH) {
            remove(level, mob);
            return;
        }
        Track track = TRACKS.get(member);
        if (track == null || !track.matches(level, mob) || !track.squad.equals(squad)) {
            track = new Track(mob, squad);
            TRACKS.put(member, track);
        } else if (now < track.latest.sentAt()) return;
        PeekCycle.Phase previousCover = track.cover;
        track.cover = phase;
        track.side = side;
        // Read the server's current state, not the previous tick's synced countdown.
        var gun = IGunOperator.fromLivingEntity(mob).getDataHolder();
        Intent intent = phase == null ? (gun.isAiming ? Intent.CONFIRM : Intent.IDLE) : switch (phase) {
            case HIDDEN -> Intent.HIDDEN;
            case PEEK_OUT -> Intent.PEEK;
            case EXPOSED -> Intent.CONFIRM;
            case WITHDRAW -> Intent.BURST_END;
        };
        // Losing a cover assignment mid-peek must retract first. A free aim may resume after the lock.
        if (phase == null && track.latest != null) {
            if (previousCover == PeekCycle.Phase.PEEK_OUT || previousCover == PeekCycle.Phase.EXPOSED) {
                intent = Intent.COVER_LOST;
            }
            else if (track.latest.phase() == GunnerAnimation.Phase.WITHDRAW) intent = Intent.IDLE;
        }
        Side leaning = side == null || phase == null ? Side.CENTER
                : side == CoverTactics.Side.LEFT ? Side.LEFT : Side.RIGHT;
        boolean prone = OpenProne.active(mob) || gun.isCrawling && !mob.isSwimming();
        Snapshot state = track.timeline.update(now, intent, prone, leaning, gun.reloadStateType.isReloading());
        publish(level, mob, track, state);
    }

    /** Optional immediate transition hook for an already admitted gunner, including same-tick retreat. */
    public static void onPhaseChanged(ServerLevel level, Pillager mob, PeekCycle.Phase phase,
                                      CoverTactics.Side side, long now) {
        Track track = TRACKS.get(mob.getUUID());
        if (track != null && track.matches(level, mob)) tick(level, track.squad, mob.getUUID(), mob, now, phase, side);
    }

    private static void firePost(GunFirePostEvent event) {
        if (event.getLogicalSide() == LogicalSide.SERVER && event.getShooter() instanceof Pillager mob
                && mob.level() instanceof ServerLevel level) {
            onShot(level, mob, level.getGameTime());
        }
    }

    /** Only call from the successful SERVER GunFirePostEvent path, never from both sides/trigger attempts. */
    public static void onShot(ServerLevel level, Pillager mob, long now) {
        Track track = TRACKS.get(mob.getUUID());
        if (track == null || !track.matches(level, mob) || now < track.latest.sentAt() || !eligible(mob, track.squad)) return;
        publish(level, mob, track, track.timeline.shot(now));
    }

    public static void remove(ServerLevel level, Pillager mob) {
        Track track = TRACKS.get(mob.getUUID());
        if (track != null && track.matches(level, mob)) {
            TRACKS.remove(mob.getUUID());
            broadcast(level, mob, null);
        }
    }

    private static boolean eligible(Pillager mob, UUID squad) {
        return mob.isAlive() && !mob.isRemoved() && mob.getPersistentData().hasUUID(MARKER)
                && mob.getPersistentData().getUUID(MARKER).equals(squad)
                && IGun.getIGunOrNull(mob.getMainHandItem()) != null;
    }

    private static void publish(ServerLevel level, Pillager mob, Track track, Snapshot state) {
        track.latest = state;
        Snapshot old = track.sent;
        if (old == null || old.phase() != state.phase() || old.started() != state.started()
                || old.side() != state.side() || old.prone() != state.prone() || old.shots() != state.shots()
                || state.sentAt() - old.sentAt() >= 10) {
            track.sent = state;
            broadcast(level, mob, state);
        }
    }

    private static GunnerAnimationPayload packet(Pillager mob, Snapshot state) {
        return new GunnerAnimationPayload(mob.getId(), mob.getUUID(), mob.level().dimension().location(), ++version, state);
    }

    private static void broadcast(ServerLevel level, Pillager mob, Snapshot state) {
        var watchers = level.getChunkSource().chunkMap.getPlayersWatching(mob);
        if (watchers.isEmpty()) return;
        var packet = packet(mob, state);
        for (ServerPlayer player : watchers) send(player, packet);
    }

    private static void send(ServerPlayer player, GunnerAnimationPayload packet) {
        if (NetworkRegistry.hasChannel(player.connection, GunnerAnimationPayload.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, packet);
        }
    }

    private static void start(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof Pillager mob) {
            Track track = TRACKS.get(mob.getUUID());
            if (track != null && track.matches(player.serverLevel(), mob) && eligible(mob, track.squad)) {
                send(player, packet(mob, track.latest));
            }
        }
    }

    private static void stop(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof Pillager mob
                && TRACKS.containsKey(mob.getUUID())) send(player, packet(mob, null));
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Pillager mob) remove(level, mob);
    }

    private static void expire(ServerTickEvent.Post event) {
        var iter = TRACKS.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Track track = entry.getValue();
            ServerLevel level = event.getServer().getLevel(track.dimension);
            if (level == null) { iter.remove(); continue; }
            long age = level.getGameTime() - track.latest.sentAt();
            if (age < 0 || age > 20) {
                UUID id = entry.getKey();
                iter.remove();
                if (level.getEntity(id) instanceof Pillager mob && track.matches(level, mob)) {
                    broadcast(level, mob, null);
                }
            }
        }
    }

    private static void stopped(ServerStoppedEvent event) { TRACKS.clear(); }
}
