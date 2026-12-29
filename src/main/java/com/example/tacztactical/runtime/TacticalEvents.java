package com.example.tacztactical.runtime;

import com.example.tacztactical.Tacztactical;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = Tacztactical.MOD_ID)
public final class TacticalEvents {
    private static final String FIRED_AT = "tacztactical.firedAt";
    private TacticalEvents() {}

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        SquadCommands.register(event.getDispatcher());
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().overworld();
        if (level != null) SquadManager.get(level).tick(level);
    }

    @SubscribeEvent public static void join(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof Projectile projectile) {
            // Stamp the volley once at launch, not at impact. No map retaining bullets or shooters.
            if (!event.loadedFromDisk() && level.dimension() == Level.OVERWORLD
                    && projectile.getOwner() instanceof ServerPlayer && !SquadManager.get(level).squads.isEmpty()) {
                projectile.getPersistentData().putLong(FIRED_AT, level.getGameTime());
            }
            return;
        }
        if (!(event.getEntity() instanceof Pillager p) || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        Encounter e = SquadManager.get(level).owner(p);
        if (e == null || level.dimension() != Level.OVERWORLD) {
            event.setCanceled(true);
            return;
        }
        // Do not query chunks or operate the gun while the chunk is still being deserialized.
        SquadCommands.prepare(p);
        var m = e.members.get(p.getUUID());
        if (event.loadedFromDisk()) {
            m.needsDraw = true;
            m.nextDraw = 0;
        }
        m.missingSince = -1;
        m.aiming = m.prone = false;
        m.forgetContact();
    }

    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Pillager p)
                || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        SquadManager manager = SquadManager.get(level);
        Encounter e = manager.owner(p);
        if (e == null) return;
        var reason = p.getRemovalReason();
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            manager.unloaded(e.members.get(p.getUUID()));
            // Reconcile the player's dimension/logout first on the next server tick.
            if (e.target != null && !e.waiting() && !e.paused()) e.unloadPending = true;
        } else if (reason != null) manager.lost(level, e, p.getUUID(), reason == Entity.RemovalReason.KILLED);
    }

    private static Entity attacker(DamageSource source) {
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return null;
        if (source.getDirectEntity() instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            return owner != null ? owner : source.getEntity();
        }
        // Do not credit environmental damage, thorns or primed TNT to the last player involved.
        return source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypeTags.IS_PROJECTILE)
                ? source.getEntity() : null;
    }

    private static boolean opponent(Pillager p, ServerPlayer player) {
        return player.level() == p.level() && Perception.valid(player) && !p.isAlliedTo(player);
    }

    @SubscribeEvent public static void damage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity().level() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof Pillager) && !(event.getEntity() instanceof ServerPlayer)) return;
        Entity attacker = attacker(event.getSource());
        if (attacker instanceof ServerPlayer player && event.getEntity() instanceof Pillager p) {
            if (!p.getPersistentData().hasUUID(SquadManager.MARKER) || !opponent(p, player)) return;
            SquadManager manager = SquadManager.get(level);
            Encounter e = manager.owner(p);
            if (e == null) return;
            e.participants.add(player.getUUID());
            if (!e.waiting() && SquadManager.limit() > 0) {
                long now = level.getGameTime();
                // A new hostile player may take over an offline encounter; a bystander cannot.
                if (e.paused() && !player.getUUID().equals(e.target)) e.resume(now);
                if (e.paused()) return;
                Entity direct = event.getSource().getDirectEntity();
                long firedAt = direct instanceof Projectile && direct.getPersistentData().contains(FIRED_AT, Tag.TAG_LONG)
                        ? direct.getPersistentData().getLong(FIRED_AT) : now;
                var gun = direct instanceof EntityKineticBullet bullet ? bullet.getGunId() : null;
                Perception.hit(level, e, e.members.get(p.getUUID()), p, player, now, firedAt,
                        gun == null ? null : gun.toString());
            }
            manager.setDirty();
        } else if (attacker instanceof Pillager p && event.getEntity() instanceof ServerPlayer player
                && p.getPersistentData().hasUUID(SquadManager.MARKER) && opponent(p, player)) {
            SquadManager manager = SquadManager.get(level);
            Encounter e = manager.owner(p);
            if (e != null && e.participants.add(player.getUUID())) manager.setDirty();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void death(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Pillager p) || !(p.level() instanceof ServerLevel level)
                || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        SquadManager manager = SquadManager.get(level);
        Encounter e = manager.owner(p);
        if (e == null) return;
        if (attacker(event.getSource()) instanceof ServerPlayer player && opponent(p, player)) e.participants.add(player.getUUID());
        manager.lost(level, e, p.getUUID(), true);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { player(event, true); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { player(event, false); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { player(event, false); }

    private static void player(PlayerEvent event, boolean logout) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) return;
        ServerLevel home = level.getServer().overworld();
        if (home != null) SquadManager.get(home).playerChanged(home, player, logout);
    }
}
