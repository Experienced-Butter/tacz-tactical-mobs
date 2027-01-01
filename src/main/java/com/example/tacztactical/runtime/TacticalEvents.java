package com.example.tacztactical.runtime;

import com.example.tacztactical.Tacztactical;
import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.spawn.MonsterSpawnSuppression;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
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
        if (level != null) {
            SquadManager manager = SquadManager.get(level);
            manager.tick(level);
            manager.trace.flush(level);
        }
    }

    @SubscribeEvent public static void stopping(ServerStoppingEvent event) {
        ServerLevel level = event.getServer().overworld();
        if (level != null) SquadManager.get(level).trace.flush(level);
    }

    static boolean tactical(Entity entity) {
        return entity instanceof Pillager p && p.getPersistentData().hasUUID(SquadManager.MARKER);
    }

    /** Preserve an existing legal player target. Never cancel the hit. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void isolateMonsterAggro(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel
                && MonsterDefensePolicy.attackTarget(event.getTargetType())
                && MonsterDefensePolicy.blockTarget(mob.getClass(), tactical(mob), tactical(event.getNewAboutToBeSetTarget()))) {
            event.setCanceled(true);
        }
    }

    /** Repair only this entity's own references before its goals run. Never resolve an attacker by UUID. */
    @SubscribeEvent public static void clearRetaliation(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob instanceof Enemy) || !(mob.level() instanceof ServerLevel)
                || mob.isRemoved() || tactical(mob)) return;
        boolean staleAttacker = tactical(mob.getLastHurtByMob());
        if (staleAttacker) mob.setLastHurtByMob(null);
        // Some mobs expose the brain's ATTACK_TARGET via getTarget(), not the vanilla Mob field.
        // Check registration via hasMemoryValue: ordinary goal-driven zombies need not register either slot.
        var brain = mob.getBrain();
        boolean staleHurt = brain.hasMemoryValue(MemoryModuleType.HURT_BY_ENTITY)
                && tactical(brain.getMemory(MemoryModuleType.HURT_BY_ENTITY).orElse(null));
        if (staleHurt) brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
        boolean staleMemory = brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && tactical(brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null));
        if (staleMemory) brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        boolean staleGoal = tactical(mob.getTarget());
        if (staleGoal) mob.setTarget(null);
        if (!staleGoal && !staleMemory && !staleHurt && !staleAttacker) return; // Walking alone isn't aggression.
        // MoveToTargetSink can rebuild a stopped path from a retained entity tracker. Never
        // infer its owner from coordinates, or interrupt an unrelated walk / legal attack.
        var walk = brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)
                ? brain.getMemory(MemoryModuleType.WALK_TARGET).orElse(null) : null;
        boolean staleWalk = walk != null && walk.getTarget() instanceof EntityTracker tracker && tactical(tracker.getEntity());
        if (staleWalk) brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        if (MonsterDefensePolicy.stopPursuit(staleGoal || staleMemory || staleWalk, mob.getTarget() != null,
                brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET), brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)))
            mob.getNavigation().stop();
    }

    private static boolean blockReinforcement(ServerLevel level, Mob mob, MobSpawnType type, double x, double y, double z) {
        if (type != MobSpawnType.REINFORCEMENT || mob == null || !TacticalConfig.SPEC.isLoaded()) return false;
        // NeoForge throws for late setSpawnCancelled calls on a mob already added to the level.
        if (!MonsterDefensePolicy.pendingSpawn(mob.level() == level, mob.isAddedToLevel(), mob.isRemoved(), x, y, z)) return false;
        int radius = TacticalConfig.MONSTER_SPAWN_SUPPRESSION_RADIUS.get();
        return MonsterDefensePolicy.blockSpawn(type, TacticalConfig.BLOCK_MONSTER_REINFORCEMENTS.get(),
                mob.getClass(), tactical(mob), radius, () -> level.getEntitiesOfClass(Pillager.class,
                        new net.minecraft.world.phys.AABB(x, y, z, x, y, z).inflate(radius + .001),
                        p -> tactical(p) && p.isAlive() && !p.isRemoved() && !p.isSpectator()).stream()
                        .mapToDouble(p -> p.distanceToSqr(x, y, z)));
    }

    // Zombie.hurt can reach finalizeSpawn directly, without the natural-spawner PositionCheck.
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void suppressReinforcement(FinalizeSpawnEvent event) {
        if (event.getLevel() instanceof ServerLevel level && blockReinforcement(level, event.getEntity(),
                event.getSpawnType(), event.getX(), event.getY(), event.getZ())) {
            event.setSpawnCancelled(true);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void suppressNaturalMonsters(PositionCheck event) {
        if (event.getLevel() instanceof ServerLevel server && blockReinforcement(server, event.getEntity(),
                event.getSpawnType(), event.getX(), event.getY(), event.getZ())) {
            event.setResult(PositionCheck.Result.FAIL);
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level) || event.getResult() != PositionCheck.Result.DEFAULT
                || !TacticalConfig.SPEC.isLoaded()) return;
        var mob = event.getEntity();
        boolean natural = event.getSpawnType() == MobSpawnType.NATURAL && event.getSpawner() == null;
        boolean hostile = mob instanceof Enemy && mob.getType().getCategory() == MobCategory.MONSTER
                && "minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace());
        boolean tactical = mob instanceof Pillager && mob.getPersistentData().hasUUID(SquadManager.MARKER);
        if (!MonsterSpawnSuppression.eligible(TacticalConfig.ENABLE_MONSTER_SPAWN_SUPPRESSION.get(),
                natural, hostile, tactical)) return;

        double chance = TacticalConfig.MONSTER_SPAWN_SUPPRESSION_CHANCE.get();
        if (chance == 0.0) return;
        var squads = SquadManager.get(level).squads.values();
        if (squads.isEmpty()) return;
        // Resolve roster UUIDs in this level only. Never load chunks or use a stale encounter anchor.
        var distances = squads.stream().flatMap(squad -> squad.members.keySet().stream()
                        .map(id -> SquadManager.loaded(level, squad, id)))
                .filter(member -> member != null && member.level() == level && !member.isSpectator())
                .mapToDouble(member -> member.distanceToSqr(event.getX(), event.getY(), event.getZ()));
        if (MonsterSpawnSuppression.reject(TacticalConfig.MONSTER_SPAWN_SUPPRESSION_RADIUS.get(),
                chance, distances, level.getRandom()::nextDouble)) {
            event.setResult(PositionCheck.Result.FAIL);
        }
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
            else if (projectile instanceof EntityKineticBullet) {
                // Only stamp disposable rounds. Do not turn a player's trident/pearl into arena cleanup.
                var arena = SquadManager.get(level).arena;
                var team = arena.playerTeam(shooter.getUUID());
                if (team != null) {
                    stamp.putUUID(FIRED_SQUAD, team.id);
                    stamp.putUUID(FIRED_FACTION, team.faction);
                    stamp.putBoolean(ARENA, true);
                    arena.projectiles.add(projectile.getUUID());
                }
            }
            stamp.putLong(FIRED_AT, level.getGameTime());
            SquadManager.get(level).trackedProjectiles.add(projectile.getUUID());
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
        if (event.getLevel() instanceof ServerLevel home && event.getEntity() instanceof Projectile)
            SquadManager.get(home).trackedProjectiles.remove(event.getEntity().getUUID());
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

    private static boolean environmental(DamageSource source) {
        return source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_FALL) || source.getDirectEntity() instanceof PrimedTnt
                || source.getDirectEntity() instanceof MinecartTNT;
    }

    private static Entity attacker(DamageSource source) {
        if (environmental(source)) return null;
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

    /** The launch stamp remains authoritative even if the shooter died in flight. */
    static boolean allowStampedBullet(boolean fighting, boolean firedArena, UUID firedSquad, UUID firedFaction,
                                      boolean victimArena, UUID victimSquad, UUID victimFaction) {
        return allowDirectDamage(fighting, firedArena, firedSquad, firedFaction, victimArena, victimSquad, victimFaction);
    }

    private static Encounter combatOwner(ServerLevel level, Entity entity) {
        if (entity instanceof ServerPlayer player && player.level() == level)
            return SquadManager.get(level).arena.playerTeam(player.getUUID());
        return owner(level, entity);
    }

    /** A rival lock controls targeting and scoring, not damage. Null identities include bystanders and the environment. */
    static boolean allowDirectDamage(boolean fighting, boolean shooterArena, UUID shooterSquad, UUID shooterFaction,
                                     boolean victimArena, UUID victimSquad, UUID victimFaction) {
        if (!fighting && (victimArena || shooterArena)) return false;
        return (shooterSquad == null || !shooterSquad.equals(victimSquad))
                && (shooterFaction == null || !shooterFaction.equals(victimFaction));
    }

    /** Do not treat all illagers as allies. A launch stamp outlives a shooter removed in flight. */
    @SubscribeEvent(priority = EventPriority.HIGHEST) public static void incoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        Encounter victim = combatOwner(level, event.getEntity());
        boolean victimArena = victim != null && victim.arena;
        UUID victimId = victim == null ? null : victim.id;
        UUID victimFaction = victim == null ? null : victim.faction;
        DamageSource source = event.getSource();
        if (source.getDirectEntity() instanceof Projectile bullet && (bullet.getPersistentData().hasUUID(FIRED_FACTION)
                || bullet.getPersistentData().hasUUID(FIRED_SQUAD))) {
            var stamp = bullet.getPersistentData();
            // A player may leave or switch sides while a round is airborne. Protect both the
            // original side (stamp below) and the current side; never transfer a round to a new match.
            var arena = SquadManager.get(level).arena;
            UUID team = stamp.hasUUID(FIRED_SQUAD) ? stamp.getUUID(FIRED_SQUAD) : null;
            boolean foreign = stamp.getBoolean(ARENA) && team != null
                    && !team.equals(arena.redSquad()) && !team.equals(arena.blueSquad());
            boolean nowFriendly = victim != null && bullet.getOwner() instanceof ServerPlayer player
                    && arena.playerTeam(player.getUUID()) == victim;
            if (foreign || nowFriendly || !allowStampedBullet(arena.fighting(), stamp.getBoolean(ARENA),
                    stamp.hasUUID(FIRED_SQUAD) ? stamp.getUUID(FIRED_SQUAD) : null,
                    stamp.hasUUID(FIRED_FACTION) ? stamp.getUUID(FIRED_FACTION) : null,
                    victimArena, victimId, victimFaction)) {
                event.setCanceled(true);
            }
            return;
        }
        // Unlike attacker(), permissions must retain ownership of TNT and other indirect damage.
        Entity raw = source.getEntity();
        if (source.getDirectEntity() instanceof Projectile shot && shot.getOwner() != null) raw = shot.getOwner();
        Encounter shooter = combatOwner(level, raw);
        if (shooter == null && !victimArena) return;
        if (!allowDirectDamage(SquadManager.get(level).arena.fighting(), shooter != null && shooter.arena,
                shooter == null ? null : shooter.id, shooter == null ? null : shooter.faction,
                victimArena, victimId, victimFaction)) {
            event.setCanceled(true);
        }
    }

    static boolean creditable(Encounter victim, Encounter shooter) {
        return victim.hostile(shooter) && (!victim.arena || shooter.id.equals(victim.rival));
    }

    /** Only the currently opposed roster/player counts. A null shooter cannot earn environmental credit. */
    static void creditDamage(Encounter shooter, Encounter victim, UUID id, double damage) {
        if (shooter == null || id == null || shooter.waiting() || shooter.paused()) return;
        if (shooter.playerMode()) {
            if (victim != null || !id.equals(shooter.target)) return;
            shooter.beginForceEstimate(id, 1);
        } else {
            if (victim == null || !victim.id.equals(shooter.rival) || !victim.members.containsKey(id)
                    || !creditable(victim, shooter)) return;
            shooter.beginForceEstimate(victim.id, victim.members.size());
        }
        shooter.recordDamage(id, damage);
    }

    private static void traceDamage(ServerLevel level, Encounter e, net.minecraft.world.entity.LivingEntity p,
                                    DamageSource source, String event, float amount) {
        if (!TacticalTrace.enabled()) return;
        Entity direct = source.getDirectEntity();
        Entity raw = source.getEntity();
        Encounter owner = owner(level, raw);
        UUID fired = direct instanceof Projectile && direct.getPersistentData().hasUUID(FIRED_SQUAD)
                ? direct.getPersistentData().getUUID(FIRED_SQUAD) : owner == null ? null : owner.id;
        String attacker = fired != null ? fired.equals(e.rival) ? "RIVAL" : "SQUAD"
                : raw instanceof ServerPlayer ? "PLAYER" : raw != null ? "OTHER_ENTITY"
                : direct instanceof Projectile ? "UNOWNED_PROJECTILE" : "ENVIRONMENT";
        String via = direct instanceof PrimedTnt ? "TNT" : direct instanceof MinecartTNT ? "TNT_MINECART"
                : source.is(DamageTypeTags.IS_EXPLOSION) ? "EXPLOSION" : direct instanceof Projectile ? "PROJECTILE"
                : source.is(DamageTypeTags.IS_FIRE) ? "FIRE" : source.is(DamageTypeTags.IS_FALL) ? "FALL" : "DIRECT";
        if (p instanceof ServerPlayer) {
            TacticalTrace.log(level, e, null, event, "cause", source.getMsgId(), "via", via,
                    "attacker", attacker, "sourceSquad", TacticalTrace.code(fired), "amount", amount > 0 ? amount : null,
                    "health", p.getHealth());
            return;
        }
        TacticalTrace.log(level, e, e.members.get(p.getUUID()), event, "cause", source.getMsgId(), "via", via,
                "attacker", attacker, "sourceSquad", TacticalTrace.code(fired), "amount", amount > 0 ? amount : null,
                "health", p.getHealth(), "pos", p.position());
    }

    private static void oppose(ServerLevel level, Encounter e, Encounter enemy, UUID shooter, long now) {
        var previous = e.target;
        var earlier = e.command;
        e.oppose(enemy, shooter, now);
        TacticalTrace.target(level, e, previous, earlier, "squad_contact");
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
        SquadManager manager = SquadManager.get(level);
        if (event.getEntity() instanceof ServerPlayer player) {
            // Stamp evidence survives a shooter dying in flight; direct hits use the owner.
            Entity direct = event.getSource().getDirectEntity();
            UUID arenaSquad = direct instanceof Projectile bullet && bullet.getPersistentData().getBoolean(ARENA)
                    && bullet.getPersistentData().hasUUID(FIRED_SQUAD) ? bullet.getPersistentData().getUUID(FIRED_SQUAD)
                    : shooter != null && shooter.arena ? shooter.id : null;
            manager.arena.playerUnderFire(level, player, arenaSquad);
            Encounter defending = manager.arena.playerTeam(player.getUUID());
            if (defending != null) traceDamage(level, defending, player, event.getSource(),
                    "ARENA_PLAYER_DAMAGE", event.getNewDamage());
            if (defending != null && defending.rival.equals(arenaSquad) && !environmental(event.getSource())
                    && (attacker instanceof Pillager || direct instanceof EntityKineticBullet
                        && direct.getPersistentData().hasUUID(FIRED_BY))) {
                var attacking = manager.squads.get(arenaSquad);
                if (creditable(defending, attacking)) attacking.confirmedHits++;
            }
            if (shooter != null && shooter.playerMode() && attacker instanceof Pillager p && opponent(p, player)) {
                creditDamage(shooter, null, player.getUUID(), event.getNewDamage());
                if (shooter.participants.add(player.getUUID())) manager.setDirty();
            }
            return;
        }
        Pillager p = (Pillager) event.getEntity();
        Encounter e = owner(level, p);
        if (e == null) return;
        traceDamage(level, e, p, event.getSource(), "DAMAGE", event.getNewDamage());
        Entity direct = event.getSource().getDirectEntity();
        if (e.arena) {
            if (attacker instanceof ServerPlayer player) manager.arena.playerHitSquad(level, player, e.id);
            else if (direct instanceof PrimedTnt tnt && tnt.getOwner() instanceof ServerPlayer player)
                manager.arena.playerHitSquad(level, player, e.id);
        }
        long now = level.getGameTime();
        long firedAt = direct instanceof Projectile && direct.getPersistentData().contains(FIRED_AT, Tag.TAG_LONG)
                ? direct.getPersistentData().getLong(FIRED_AT) : now;
        var gun = direct instanceof EntityKineticBullet bullet ? bullet.getGunId() : null;
        String gunId = gun == null ? null : gun.toString();
        var m = e.members.get(p.getUUID());
        if (e.arena && attacker instanceof ServerPlayer player && CombatTarget.valid(level, e, p, player)) {
            Encounter attacking = manager.arena.playerTeam(player.getUUID());
            oppose(level, e, attacking, player.getUUID(), now);
            creditDamage(attacking, e, p.getUUID(), event.getNewDamage());
            // Only the struck AI receives evidence. The player issues no contact report or orders.
            Perception.hit(level, e, m, p, player, now, firedAt, gunId);
        } else if (attacker instanceof ServerPlayer player && e.playerMode() && opponent(p, player)) {
            e.participants.add(player.getUUID());
            if (!e.waiting() && SquadManager.limit() > 0) {
                // A new hostile player may take over an offline encounter; a bystander cannot.
                if (e.paused() && !player.getUUID().equals(e.target)) e.resume(now);
                if (e.paused()) return;
                Perception.hit(level, e, m, p, player, now, firedAt, gunId);
            }
            manager.setDirty();
        } else if (attacker instanceof Pillager gunner && creditable(e, shooter) && SquadManager.limit() > 0
                && !e.waiting() && !e.paused() && (!e.arena || manager.arena.fighting())) {
            oppose(level, e, shooter, gunner.getUUID(), now);
            oppose(level, shooter, e, p.getUUID(), now);
            creditDamage(shooter, e, p.getUUID(), event.getNewDamage());
            if (Perception.hit(level, e, m, p, gunner, now, firedAt, gunId)) shooter.confirmedHits++;
            manager.setDirty();
        } else if (e.arena && manager.arena.fighting() && direct instanceof EntityKineticBullet bullet
                && !environmental(event.getSource()) && bullet.getPersistentData().hasUUID(FIRED_BY)
                && bullet.getPersistentData().getBoolean(ARENA) && bullet.getPersistentData().hasUUID(FIRED_SQUAD)
                && bullet.getPersistentData().getUUID(FIRED_SQUAD).equals(e.rival)) {
            // The shooter may already have died. Credit the launch, but do not aim at a corpse.
            Encounter team = manager.squads.get(e.rival);
            creditDamage(team, e, p.getUUID(), event.getNewDamage());
            if (e.hostile(team) && e.hit(bullet.getPersistentData().getUUID(FIRED_BY), m,
                    Perception.classify(gunId), firedAt, now).counted()) team.confirmedHits++;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST) public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level() instanceof ServerLevel home
                && home.dimension() == Level.OVERWORLD) {
            var arena = SquadManager.get(home).arena;
            var victim = arena.playerTeam(player.getUUID());
            if (victim != null) {
                traceDamage(home, victim, player, event.getSource(), "ARENA_PLAYER_DEATH", 0);
                countPlayerKill(home, victim, attacker(event.getSource()));
                victim.playerDeaths++;
                arena.leave(player.getUUID());
                String side = victim.id.equals(arena.redSquad()) ? "red" : "blue";
                player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                        "你已阵亡并离队。若本局仍在进行，重生后回到竞技场，输入 /tacztactical arena join " + side + " 重新参战。"));
            }
            return;
        }
        if (!(event.getEntity() instanceof Pillager p) || !(p.level() instanceof ServerLevel level)
                || !p.getPersistentData().hasUUID(SquadManager.MARKER)) return;
        SquadManager manager = SquadManager.get(level);
        Encounter e = manager.owner(p);
        if (e == null) return;
        traceDamage(level, e, p, event.getSource(), "DEATH", 0);
        Entity attacker = attacker(event.getSource());
        if (e.arena) countPlayerKill(level, e, attacker);
        if (e.playerMode() && attacker instanceof ServerPlayer player && opponent(p, player)) e.participants.add(player.getUUID());
        Encounter shooter = owner(level, attacker);
        if (creditable(e, shooter) && !e.paused() && !e.waiting() && SquadManager.limit() > 0
                && (!e.arena || manager.arena.fighting())) oppose(level, e, shooter, attacker.getUUID(), level.getGameTime());
        manager.lost(level, e, p.getUUID(), true);
    }

    private static void countPlayerKill(ServerLevel level, Encounter victim, Entity attacker) {
        if (!(attacker instanceof ServerPlayer player)) return;
        var team = combatOwner(level, player);
        if (creditable(victim, team) && CombatTarget.activePlayer(level, team, player.getUUID()) == player)
            team.playerKills++;
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { player(event, true); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { player(event, false); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { player(event, false); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.level() instanceof ServerLevel level)
            SquadManager.get(level.getServer().overworld()).arena.leave(player.getUUID());
    }

    private static void player(PlayerEvent event, boolean logout) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) return;
        ServerLevel home = level.getServer().overworld();
        if (home != null) {
            var manager = SquadManager.get(home);
            manager.arena.leave(player.getUUID());
            manager.playerChanged(home, player, logout);
        }
    }
}
