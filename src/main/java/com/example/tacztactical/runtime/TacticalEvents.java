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
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.UUID;

@EventBusSubscriber(modid = Tacztactical.MOD_ID)
public final class TacticalEvents {
    private static final String FIRED_AT = "tacztactical.firedAt";
    private static final String FIRED_BY = "tacztactical.firedBy";
    private static final String FIRED_SQUAD = "tacztactical.firedSquad";
    private static final String FIRED_FACTION = "tacztactical.firedFaction";
    static final String ARENA = "tacztactical.arena";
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
            var stamp = projectile.getPersistentData();
            if (event.loadedFromDisk()) {
                if (stamp.getBoolean(ARENA)) event.setCanceled(true);
                return;
            }
            if (level.dimension() != Level.OVERWORLD) return;
            Entity shooter = projectile.getOwner();
            if (shooter instanceof Pillager p && p.getPersistentData().hasUUID(SquadManager.MARKER)) {
                Encounter e = SquadManager.get(level).owner(p);
                if (e == null) return;
                stamp.putUUID(FIRED_BY, p.getUUID());
                stamp.putUUID(FIRED_SQUAD, e.id);
                stamp.putUUID(FIRED_FACTION, e.faction);
                stamp.putBoolean(ARENA, e.arena);
                if (e.arena) SquadManager.get(level).arena.projectiles.add(projectile.getUUID());
            } else if (!(shooter instanceof ServerPlayer) || SquadManager.get(level).squads.isEmpty()) return;
            stamp.putLong(FIRED_AT, level.getGameTime());
            return;
        }
        if (!(event.getEntity() instanceof Pillager p) || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        Encounter e = SquadManager.get(level).owner(p);
        if (e == null || level.dimension() != Level.OVERWORLD) {
            event.setCanceled(true);
            return;
        }
        // Do not query chunks or operate the gun while the chunk is still being deserialized.
        SquadDeployment.prepare(p);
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
        if (event.getLevel() instanceof ServerLevel home && event.getEntity() instanceof Projectile bullet
                && bullet.getPersistentData().getBoolean(ARENA)) {
            SquadManager.get(home).arena.projectiles.remove(bullet.getUUID());
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Pillager p)
                || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        SquadManager manager = SquadManager.get(level);
        Encounter e = manager.owner(p);
        if (e == null) return;
        var reason = p.getRemovalReason();
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            manager.unloaded(e.members.get(p.getUUID()));
            // Reconcile the player's dimension/logout first on the next server tick.
            if (e.playerMode() && e.target != null && !e.waiting() && !e.paused()) e.unloadPending = true;
        } else if (reason != null) manager.lost(level, e, p.getUUID(), reason == Entity.RemovalReason.KILLED);
    }

    private static Entity attacker(DamageSource source) {
        if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_FALL)) return null;
        if (source.getDirectEntity() instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            return owner != null ? owner : source.getEntity();
        }
        // Do not credit environmental damage, thorns or primed TNT to the last player involved.
        return source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypeTags.IS_PROJECTILE)
                ? source.getEntity() : null;
    }

    private static boolean opponent(Pillager p, ServerPlayer player) {
        return player.level() == p.level() && Perception.valid(player) && !p.isAlliedTo(player);
    }

    private static Encounter owner(ServerLevel level, Entity entity) {
        return entity instanceof Pillager p && p.level() == level && p.getPersistentData().hasUUID(SquadManager.MARKER)
                ? SquadManager.get(level).owner(p) : null;
    }

    /** Pure verdict for a stamped AI bullet. {@code victimMarked} means the victim belongs to a tracked squad. */
    static boolean allowStampedBullet(boolean firedArena, UUID firedSquad, UUID firedFaction,
                                      boolean victimMarked, boolean victimArena, UUID victimRival, UUID victimFaction) {
        if (firedArena) {
            return victimMarked && victimArena && firedSquad != null && firedSquad.equals(victimRival)
                    && firedFaction != null && victimFaction != null && !firedFaction.equals(victimFaction);
        }
        if (!victimMarked) return true;
        return !victimArena && (firedFaction == null || !firedFaction.equals(victimFaction));
    }

    /** Pure verdict for non-stamped damage. Arena victims only accept damage from their locked rival roster. */
    static boolean allowDirectDamage(boolean victimMarked, boolean victimArena,
                                     boolean victimHostileToShooter, UUID victimRival,
                                     boolean shooterMarked, boolean shooterArena, UUID shooterId) {
        if (victimArena) {
            return victimMarked && shooterMarked && shooterArena && victimHostileToShooter
                    && victimRival != null && victimRival.equals(shooterId);
        }
        if (shooterMarked && shooterArena) return false;
        if (shooterMarked && victimMarked && !victimHostileToShooter) return false;
        return true;
    }

    /** Do not treat all illagers as allies. A launch stamp outlives a shooter removed in flight. */
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void incoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Encounter victim = owner(level, event.getEntity());
        if (victim != null && victim.arena && !SquadManager.get(level).arena.fighting()) {
            event.setCanceled(true);
            return;
        }
        DamageSource source = event.getSource();
        if (source.getDirectEntity() instanceof Projectile bullet && bullet.getPersistentData().hasUUID(FIRED_FACTION)) {
            var stamp = bullet.getPersistentData();
            if (!allowStampedBullet(stamp.getBoolean(ARENA),
                    stamp.hasUUID(FIRED_SQUAD) ? stamp.getUUID(FIRED_SQUAD) : null,
                    stamp.getUUID(FIRED_FACTION), victim != null, victim != null && victim.arena,
                    victim == null ? null : victim.rival, victim == null ? null : victim.faction)) {
                event.setCanceled(true);
            }
            return;
        }
        Entity attacker = attacker(source);
        Encounter shooter = owner(level, attacker);
        if (!allowDirectDamage(victim != null, victim != null && victim.arena,
                victim != null && shooter != null && victim.hostile(shooter),
                victim == null ? null : victim.rival, shooter != null, shooter != null && shooter.arena,
                shooter == null ? null : shooter.id)) {
            event.setCanceled(true);
            return;
        }
        // An arena-owned explosion/projectile without a live credited attacker must not
        // leak into players or other mobs. Post still ignores environment damage for scoring.
        Encounter rawOwner = owner(level, source.getEntity());
        if (rawOwner != null && rawOwner.arena && (victim == null || !victim.arena)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void drops(LivingDropsEvent event) {
        if (event.getEntity() instanceof Pillager p && p.getPersistentData().getBoolean(ARENA)) event.setCanceled(true);
    }

    @SubscribeEvent public static void experience(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof Pillager p && p.getPersistentData().getBoolean(ARENA)) event.setCanceled(true);
    }

    @SubscribeEvent public static void damage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity().level() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof Pillager) && !(event.getEntity() instanceof ServerPlayer)) return;
        Entity attacker = attacker(event.getSource());
        Encounter shooter = owner(level, attacker);
        if (event.getEntity() instanceof ServerPlayer player) {
            if (shooter != null && shooter.playerMode() && attacker instanceof Pillager p && opponent(p, player)
                    && shooter.participants.add(player.getUUID())) SquadManager.get(level).setDirty();
            return;
        }
        Pillager p = (Pillager) event.getEntity();
        Encounter e = owner(level, p);
        if (e == null) return;
        SquadManager manager = SquadManager.get(level);
        long now = level.getGameTime();
        Entity direct = event.getSource().getDirectEntity();
        long firedAt = direct instanceof Projectile && direct.getPersistentData().contains(FIRED_AT, Tag.TAG_LONG)
                ? direct.getPersistentData().getLong(FIRED_AT) : now;
        var gun = direct instanceof EntityKineticBullet bullet ? bullet.getGunId() : null;
        String gunId = gun == null ? null : gun.toString();
        var m = e.members.get(p.getUUID());
        if (attacker instanceof ServerPlayer player && e.playerMode() && opponent(p, player)) {
            e.participants.add(player.getUUID());
            if (!e.waiting() && SquadManager.limit() > 0) {
                // A new hostile player may take over an offline encounter; a bystander cannot.
                if (e.paused() && !player.getUUID().equals(e.target)) e.resume(now);
                if (e.paused()) return;
                Perception.hit(level, e, m, p, player, now, firedAt, gunId);
            }
            manager.setDirty();
        } else if (attacker instanceof Pillager gunner && e.hostile(shooter) && SquadManager.limit() > 0
                && !e.waiting() && !e.paused() && (!e.arena || manager.arena.fighting())) {
            e.oppose(shooter, gunner.getUUID(), now);
            shooter.oppose(e, p.getUUID(), now);
            if (Perception.hit(level, e, m, p, gunner, now, firedAt, gunId)) shooter.confirmedHits++;
            manager.setDirty();
        } else if (e.arena && manager.arena.fighting() && direct instanceof EntityKineticBullet bullet
                && !event.getSource().is(DamageTypeTags.IS_EXPLOSION) && bullet.getPersistentData().hasUUID(FIRED_BY)) {
            // The shooter may already have died. Credit the launch, but do not aim at a corpse.
            Encounter team = manager.squads.get(e.rival);
            if (e.hostile(team) && e.hit(bullet.getPersistentData().getUUID(FIRED_BY), m,
                    Perception.classify(gunId), firedAt, now).counted()) team.confirmedHits++;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void death(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Pillager p) || !(p.level() instanceof ServerLevel level)
                || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        SquadManager manager = SquadManager.get(level);
        Encounter e = manager.owner(p);
        if (e == null) return;
        Entity attacker = attacker(event.getSource());
        if (e.playerMode() && attacker instanceof ServerPlayer player && opponent(p, player)) e.participants.add(player.getUUID());
        Encounter shooter = owner(level, attacker);
        if (e.hostile(shooter) && !e.paused() && !e.waiting() && SquadManager.limit() > 0
                && (!e.arena || manager.arena.fighting())) e.oppose(shooter, attacker.getUUID(), level.getGameTime());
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
