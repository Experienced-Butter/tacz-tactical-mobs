package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TimeSlicedScheduler;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.integration.animation.GunnerAnimationServer;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One manager per server, owned by overworld SavedData. An absent roster entry permanently
 * retires that marked UUID, including entities which were unloaded during clear/timeout. */
final class SquadManager extends SavedData {
    static final String MARKER = "tacztactical.squad";
    private static final Factory<SquadManager> FACTORY = new Factory<>(SquadManager::new, SquadManager::load);
    final Map<UUID, Encounter> squads = new LinkedHashMap<>();
    final ArenaDirector arena = new ArenaDirector();
    final CoverOccupancy occupancy = new CoverOccupancy();
    final TacticalTrace trace = new TacticalTrace();
    final NaturalEncounterDirector.Clock naturalClock = new NaturalEncounterDirector.Clock();
    final Set<UUID> trackedProjectiles = new HashSet<>();
    private final NearMissSensor nearMissSensor = new NearMissSensor();
    private final TimeSlicedScheduler senses = new TimeSlicedScheduler(12, 2);

    static SquadManager get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, "tacztactical_squads");
    }

    static int limit() {
        return TacticalConfig.SPEC.isLoaded() && TacticalConfig.ENABLE_TACTICAL_AI.get()
                ? TacticalConfig.MAX_ACTIVE_GUNNERS.get() : 0;
    }

    int count() { return squads.values().stream().filter(e -> !e.arena).mapToInt(e -> e.members.size()).sum(); }

    Encounter owner(Pillager p) {
        CompoundTag data = p.getPersistentData();
        if (!data.hasUUID(MARKER)) return null;
        Encounter e = squads.get(data.getUUID(MARKER));
        return e != null && e.members.containsKey(p.getUUID()) ? e : null;
    }

    static Pillager loaded(ServerLevel level, Encounter e, UUID id) {
        return id != null && level.getEntity(id) instanceof Pillager p && p.isAlive()
                && p.getPersistentData().hasUUID(MARKER) && e.id.equals(p.getPersistentData().getUUID(MARKER))
                && level.isPositionEntityTicking(p.blockPosition()) ? p : null;
    }

    private static SquadManager load(CompoundTag root, HolderLookup.Provider registries) {
        SquadManager manager = new SquadManager();
        for (Tag entry : root.getList("squads", Tag.TAG_COMPOUND)) {
            try {
                Encounter e = EncounterCodec.read((CompoundTag) entry);
                if (e != null && !e.arena) manager.squads.putIfAbsent(e.id, e);
            } catch (IllegalArgumentException ex) {
                LogUtils.getLogger().warn("Skipping invalid tactical encounter: {}", ex.getMessage());
            }
        }
        return manager;
    }

    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        // Matches and their region tickets are session-only. Join rejects any orphaned marked UUID.
        for (Encounter e : squads.values()) if (!e.arena) list.add(EncounterCodec.write(e));
        root.put("squads", list);
        return root;
    }

    void retire(ServerLevel level, Encounter e) {
        if (!squads.remove(e.id, e)) return;
        long now = level != null ? level.getGameTime() : e.squadCommand == null ? 0 : e.squadCommand.openedAt();
        e.phase.disbandCommand(level, e, now, "encounter_ended");
        occupancy.retire(e.id);
        e.state = CombatState.ENDED;
        for (var member : e.members.values()) {
            senses.cancel(member.perceptionTask);
            if (level.getEntity(member.id) instanceof Pillager p && p.getPersistentData().hasUUID(MARKER)
                    && e.id.equals(p.getPersistentData().getUUID(MARKER))) p.discard();
        }
        setDirty();
    }

    void unloaded(Encounter.Member member) {
        occupancy.remove(member.id);
        member.peek = null;
        member.terrain.reset();
        senses.cancel(member.perceptionTask);
        member.perceptionTask = 0;
        member.needsDraw = true;
        member.nextGuard = 0;
        member.forgetContact();
    }

    void lost(ServerLevel level, Encounter e, UUID id, boolean died) {
        if (level != null && e.members.containsKey(id)) e.phase.cancelOpen(level, e,
                id.equals(e.captain) ? (died ? "captain_down" : "captain_missing") : "roster_changed");
        var member = e.members.remove(id);
        if (member != null && died) e.breaker.casualty();
        if (member == null) return;
        var released = occupancy.remove(id);
        if (released != null && level != null) TacticalTrace.log(level, e, member, "COVER_RELEASE",
                "cover", released.cover(), "feet", released.feet(), "exit", released.exit(), "reason", "member_lost");
        e.lostShots += member.shots;
        e.lostReloads += member.reloads;
        senses.cancel(member.perceptionTask);
        e.hits.removeMember(id);
        e.proposedRear = null;
        e.checkedRoutes = 0;
        if (id.equals(e.captain)) {
            var earlier = e.command;
            e.captain = null;
            e.clearOrders();
            long now = level != null ? level.getGameTime() : e.squadCommand == null ? 0 : e.squadCommand.openedAt();
            e.phase.disbandCommand(level, e, now, died ? "captain_down" : "captain_missing");
            if (died) TacticalTrace.log(level, e, member, "CAPTAIN_DOWN", "alive", e.members.size());
            TacticalTrace.commandClear(level, e, earlier, "captain_lost");
            TacticalTrace.log(level, e, member, "COMMAND_INTERRUPTED", "reason", died ? "captain_down" : "captain_missing");
            if (died) notifyParticipants(level, e, "队长阵亡，敌方指挥中断。");
        } else if (member.role == Role.SHOTGUNNER || member.role.isSpecial()) {
            e.lostSpecialist = true;
        }
        if (e.members.isEmpty() && !e.arena) retire(level, e);
        setDirty();
    }

    static void notifyParticipants(ServerLevel level, Encounter e, String text) {
        if (!e.playerMode()) return;
        if (TacticalConfig.SPEC.isLoaded() && !TacticalConfig.ENABLE_NOTIFICATIONS.get()) return;
        for (UUID id : e.participants) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) player.sendSystemMessage(Component.literal("[" + e.code() + "] " + text));
        }
    }

    void playerChanged(ServerLevel level, ServerPlayer player, boolean logout) {
        long now = level.getGameTime();
        for (Encounter e : List.copyOf(squads.values())) {
            if (!e.playerMode() || !player.getUUID().equals(e.target)) continue;
            if (logout) suspend(level, e, now);
            else reconcile(level, e, player, now);
            setDirty();
        }
    }

    private static void suspend(ServerLevel level, Encounter e, long now) {
        if (e.paused()) return;
        var earlier = e.command;
        e.suspend(now);
        TacticalTrace.commandClear(level, e, earlier, "offline");
        TacticalTrace.log(level, e, null, "SUSPEND", "reason", "offline");
    }

    private boolean reconcile(ServerLevel level, Encounter e, ServerPlayer player, long now) {
        if (!e.playerMode()) return true;
        if (e.paused() && now - e.pausedAt >= Encounter.OFFLINE_RETENTION) {
            retire(level, e);
            return false;
        }
        if (player == null) {
            if (!e.paused()) suspend(level, e, now);
            return true;
        }
        if (e.paused()) TacticalTrace.log(level, e, null, "RESUME", "pausedAt", e.pausedAt);
        e.resume(now);
        if (e.waiting() && now >= e.waitUntil) {
            retire(level, e);
            return false;
        }
        if (player.level().dimension() == Level.NETHER) {
            if (!e.waiting()) {
                var earlier = e.command;
                e.enterNether(now, TacticalConfig.SPEC.isLoaded() ? TacticalConfig.NETHER_WAIT_TICKS.get() : Encounter.NETHER_WAIT);
                TacticalTrace.commandClear(level, e, earlier, "nether_wait");
                TacticalTrace.log(level, e, null, "WAIT", "until", e.waitUntil);
            }
        } else if (player.level().dimension() != Level.OVERWORLD) {
            retire(level, e);
            return false;
        } else if (!Perception.valid(player)) {
            var earlier = e.command;
            e.patrol();
            TacticalTrace.commandClear(level, e, earlier, "invalid_player");
            TacticalTrace.log(level, e, null, "PATROL", "reason", "invalid_player");
        }
        else e.returnHome(now);
        return true;
    }

    void tick(ServerLevel level) {
        try {
            tickSquads(level);
        } catch (RuntimeException | Error failure) {
            // Never carry a partially sampled tactical authorization into another frame.
            for (var e : squads.values()) if (e.arena) {
                try { e.phase.cancelOpen(level, e, "tick_exception"); }
                catch (RuntimeException cleanup) { failure.addSuppressed(cleanup); }
            }
            throw failure;
        }
    }

    private void tickSquads(ServerLevel level) {
        long now = level.getGameTime();
        int budget = limit(), remaining = budget;
        arena.tick(level, this, now);
        for (var expired : occupancy.expire(now)) {
            var owner = squads.get(expired.squad());
            if (owner != null) TacticalTrace.log(level, owner, owner.members.get(expired.member()), "COVER_RELEASE",
                    "cover", expired.cover(), "feet", expired.feet(), "exit", expired.exit(), "reason", "ttl");
        }
        if (budget > 0) NaturalEncounterDirector.tick(level, this, now, budget);
        if (squads.isEmpty()) {
            ObserverOverlayBroadcaster.tick(level, this, now);
            return;
        }
        for (Encounter e : List.copyOf(squads.values())) {
            // A human survivor keeps the side in play but never runs an empty AI formation.
            if (e.arena && e.members.isEmpty()) continue;
            if (e.arena && !arena.fighting()) {
                e.breaker.reset(level, e, now);
                e.phase.cancelOpen(level, e, "arena_inactive");
                for (var m : e.members.values()) {
                    Pillager p = loaded(level, e, m.id);
                    if (p != null) {
                        GunnerBrain.halt(m, p);
                        GunnerAnimationServer.tick(level, e.id, m.id, p, now, null, null);
                    }
                }
                continue;
            }
            if (!e.playerMode()) CombatTarget.refresh(level, e, now);
            ServerPlayer target = CombatTarget.player(level, e);
            if (e.playerMode() && e.target != null && !reconcile(level, e, target, now)) continue;
            if (e.playerMode() && e.unloadPending && !e.paused() && !e.waiting() && e.target != null
                    && e.members.keySet().stream().noneMatch(id -> {
                        Pillager nearby = loaded(level, e, id);
                        return nearby != null && nearby.distanceToSqr(target) <= 96 * 96;
                    })) {
                retire(level, e);
                continue;
            }
            e.unloadPending = false;
            if (e.withdrawing() && now >= e.withdrawUntil) {
                TacticalTrace.log(level, e, null, "WITHDRAW_TIMEOUT", "alive", e.members.size());
                if (e.arena) { e.phase.cancelOpen(level, e, "withdraw_timeout"); e.withdrawn = true; continue; }
                retire(level, e); // Timed out / no usable path: no supplies.
                continue;
            }
            boolean active = e.arena || remaining >= e.members.size() && !e.paused() && !e.waiting();
            if (active && !e.arena) remaining -= e.members.size();
            if (active) {
                var captain = e.members.size() == 1 && e.captain != null ? loaded(level, e, e.captain) : null;
                if (e.loneCaptain(captain != null && captain.isAlive())) {
                    if (!e.soloCaptain) {
                        var m = e.members.get(e.captain);
                        if (m.peek != null) m.peek.cancel(level, e, m, captain, now, "solo_captain", false);
                        e.phase.cancelOpen(level, e, "solo_captain");
                        m.fieldReload.cancel(level, e, m, captain, now);
                        occupancy.release(m.id, false);
                        occupancy.release(m.id, true);
                        e.advance.reset(e);
                        GunnerBrain.stop(m, captain);
                        TacticalTrace.log(level, e, m, "SOLO_CAPTAIN", "hp", captain.getHealth(), "target", e.target);
                    }
                    e.disbandForSolo(level, now);
                } else if (!e.loneCaptain(true)) e.soloCaptain = false;
            }
            if (active && e.target != null) {
                e.trackProgress(now);
                e.hits.expire(now);
                if (!e.withdrawing()) {
                    var earlier = e.command;
                    if (e.expireSearch(now)) {
                        TacticalTrace.commandClear(level, e, earlier, "search_expired");
                        TacticalTrace.log(level, e, null, "PATROL", "reason", "search_expired");
                    } else if (now >= e.alertUntil && e.state != CombatState.SEARCH) {
                        e.state = CombatState.SEARCH;
                        TacticalTrace.log(level, e, null, "SEARCH_START", "seenAt", e.seenAt, "until", e.searchUntil);
                    }
                }
                if (!e.soloCaptain && e.target != null && SquadTactics.update(level, e, now)) {
                    TacticalTrace.log(level, e, null, "WITHDRAW_COMPLETE", "rear", e.rear, "alive", e.members.size());
                    if (e.arena) { e.phase.cancelOpen(level, e, "withdraw_complete"); e.withdrawn = true; continue; }
                    if (e.playerMode()) settle(level, e);
                    retire(level, e);
                    continue;
                }
            }
            if (active && e.arena && !e.soloCaptain) {
                for (var m : e.members.values()) {
                    if (m.peek == null) continue;
                    var p = loaded(level, e, m.id);
                    var hide = m.peek.assignment.cover();
                    if (p != null && !CoverCoordinator.reserve(level, e, m, hide.id(), hide.hide(), now))
                        m.peek.cancel(level, e, m, p, now, "lease_lost", false);
                }
                // No legacy mutual-quiet or role-based allocator alongside the phase owner.
                e.advance.reset(e);
                boolean emergency = e.conflict.update(level, e, arena.terrain(), now);
                if (e.phase.update(level, e, arena.terrain(), now, emergency)) {
                    e.cover.update(level, e, arena.terrain(), now);
                }
            } else if (active && !e.soloCaptain) e.openLine.deploy(level, e, now);
            if (!e.soloCaptain) e.openLine.expire(level, e, now);
            if (e.arena) e.breaker.update(level, e, now);
            int index = 0;
            for (Encounter.Member member : List.copyOf(e.members.values())) {
                Pillager p = loaded(level, e, member.id);
                if (p != null) FireControl.pollReload(level, e, member, p, now);
                if (p == null || !active) {
                    if (member.perceptionTask != 0) unloaded(member);
                    if (p != null) {
                        if (budget > 0 && (e.waiting() || e.paused())) {
                            if (!member.hazards.avoid(level, e, member, p, now)) {
                                GunnerBrain.guard(level, e, member, p, now);
                                OpenProne.prepare(level, e, member, p, now);
                            } else OpenProne.release(p);
                        }
                        else GunnerBrain.halt(member, p);
                        member.missingSince = -1;
                    } else {
                        var raw = level.getEntity(member.id);
                        if (raw != null) {
                            if (!(raw instanceof Pillager actual) || owner(actual) != e || !actual.isAlive()) {
                                lost(level, e, member.id, false);
                            } else member.missingSince = -1; // Loaded but outside the entity-ticking radius.
                        } else if (!e.waiting() && !e.paused()) {
                            if (member.missingSince < 0 || member.missingSince > now) member.missingSince = now;
                            if (now - member.missingSince > 600) lost(level, e, member.id, false);
                        }
                    }
                } else {
                    member.missingSince = -1;
                    if (member.nextGuard != 0) {
                        GunnerBrain.halt(member, p);
                        member.nextGuard = 0;
                    }
                    // Even a failed draw must not leave an old path running after command loss.
                    boolean casualty = WoundedCombat.critical(p);
                    if (!casualty && member.hazards.avoid(level, e, member, p, now)) {
                        e.breaker.interrupt(level, e, member, p, now, "hazard");
                        OpenProne.release(p);
                        member.fieldReload.cancel(level, e, member, p, now);
                        if (e.arena && !e.soloCaptain) {
                            e.conflict.interrupt(level, e, member, now);
                            e.phase.interrupt(level, e, member);
                        }
                        member.coverAfter = now + 10;
                        if (member.peek != null) member.peek.cancel(level, e, member, p, now, "danger", true);
                        GunnerAnimationServer.tick(level, e.id, member.id, p, now, null, null);
                        index++;
                        continue;
                    }
                    if (!casualty && member.needsDraw && !e.conflict.evacuating(member.id) && !e.phase.exposing(member.id)) {
                        OpenProne.release(p);
                        if (member.peek != null) member.peek.cancel(level, e, member, p, now, "draw", false);
                        if (now < member.nextDraw) {
                            GunnerAnimationServer.tick(level, e.id, member.id, p, now, null, null);
                            index++;
                            continue;
                        }
                        member.needsDraw = !TaczGunAdapter.draw(p);
                        if (member.needsDraw) {
                            member.nextDraw = now + 40;
                            GunnerAnimationServer.tick(level, e.id, member.id, p, now, null, null);
                            index++;
                            continue;
                        }
                        member.aiming = member.prone = false;
                    }
                    if (member.perceptionTask == 0) {
                        int interval = e.profile.reconBias() >= 0.75 ? 5 : 6;
                        member.perceptionTask = senses.periodic(e.id, now, interval, tick -> {
                            Pillager observer = loaded(level, e, member.id);
                            if (observer != null && !member.needsDraw && !e.paused() && !e.waiting()) {
                                Perception.scan(level, e, member, observer, tick);
                                if (e.arena && !e.soloCaptain) e.phase.observe(member, e.target, tick);
                                if (e.arena) e.cover.observe(level, e, member, observer, tick);
                            }
                        });
                    }
                    OpenProne.prepare(level, e, member, p, now);
                    GunnerBrain.tick(level, e, member, p, now, index);
                    OpenProne.finish(e, member, p);
                }
                if (p != null) {
                    PeekController peek = active && e.arena ? member.peek : null;
                    var sortie = active && e.arena ? e.phase.sortie(member.id) : null;
                    GunnerAnimationServer.tick(level, e.id, member.id, p, now,
                            sortie != null ? sortie.phase() : peek == null ? null : peek.animationPhase(),
                            sortie != null ? sortie.side() : peek == null ? null : peek.animationSide());
                }
                index++;
            }
        }
        nearMissSensor.tick(level, this, now);
        arena.finishWithdrawal(level, this, now);
        senses.tick(now);
        ObserverOverlayBroadcaster.tick(level, this, now);
        if (now % 20 == 0) setDirty();
    }

    private static void settle(ServerLevel level, Encounter e) {
        if (!e.playerMode() || !WithdrawalPolicy.canLeaveSupplies(WithdrawalPolicy.EndReason.TACTICAL_DISENGAGEMENT,
                e.withdrawing(), e.settled) || !level.hasChunkAt(BlockPos.containing(e.anchor))) return;
        e.settled = true;
        for (ItemStack stack : List.of(new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.COOKED_BEEF, 3),
                new ItemStack(level.random.nextInt(5) == 0 ? Items.DIAMOND : Items.GOLD_INGOT))) {
            level.addFreshEntity(new ItemEntity(level, e.anchor.x, e.anchor.y + 0.4, e.anchor.z, stack));
        }
        notifyParticipants(level, e, "敌方已撤离，原阵地遗留补给。");
    }
}
