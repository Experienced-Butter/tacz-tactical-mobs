package com.example.tacztactical.runtime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Resolve a contact afresh. Never hand a player's UUID to the mob lookup (or vice versa).
 * A roster lock alone grants neither coordinates to the brain nor permission to shoot. */
final class CombatTarget {
    private CombatTarget() {}

    static ServerPlayer player(ServerLevel level, Encounter e) {
        return e.playerMode() && e.target != null ? level.getServer().getPlayerList().getPlayer(e.target) : null;
    }

    static LivingEntity resolve(ServerLevel level, Encounter e) {
        if (e.target == null) return null;
        if (e.playerMode()) return player(level, e);
        Encounter enemy = SquadManager.get(level).squads.get(e.rival);
        if (isOpponent(e, enemy, e.target)) return activePlayer(level, enemy, e.target);
        return e.hostile(enemy) && enemy.members.containsKey(e.target) ? SquadManager.loaded(level, enemy, e.target) : null;
    }

    /** Joining the other side is necessary, not sufficient: sight and fire still verify the live entity. */
    static boolean isOpponent(Encounter observer, Encounter owner, UUID player) {
        return observer.arena && observer.hostile(owner) && owner.id.equals(observer.rival)
                && owner.humans.contains(player) && !observer.humans.contains(player);
    }

    static List<? extends LivingEntity> candidates(ServerLevel level, Encounter e) {
        if (e.playerMode()) return level.players();
        var result = new ArrayList<LivingEntity>();
        for (Encounter enemy : SquadManager.get(level).squads.values()) {
            if (!e.hostile(enemy) || (e.rival != null && !e.rival.equals(enemy.id))) continue;
            for (UUID id : enemy.members.keySet()) {
                Pillager p = SquadManager.loaded(level, enemy, id);
                if (p != null) result.add(p);
            }
            for (UUID id : enemy.humans) {
                if (!isOpponent(e, enemy, id)) continue;
                var player = activePlayer(level, enemy, id);
                if (player != null) result.add(player);
            }
        }
        return result;
    }

    /** Recheck the match and bounds even between the movement event and the next roster prune. */
    static ServerPlayer activePlayer(ServerLevel level, Encounter team, UUID id) {
        var arena = SquadManager.get(level).arena;
        if (team == null || arena.playerTeam(id) != team) return null;
        var player = ArenaPlayers.loaded(level, id);
        return player != null && arena.terrainCovers(player.position()) ? player : null;
    }

    static boolean valid(ServerLevel level, Encounter e, Pillager observer, LivingEntity enemy) {
        if (enemy == null || enemy.level() != level || !enemy.isAlive() || enemy.isRemoved()) return false;
        if (e.playerMode()) return enemy instanceof ServerPlayer p && Perception.valid(p) && !observer.isAlliedTo(p);
        if (enemy instanceof ServerPlayer player) {
            UUID id = player.getUUID();
            var team = SquadManager.get(level).arena.playerTeam(id);
            return isOpponent(e, team, id) && activePlayer(level, team, id) == player;
        }
        // Vanilla considers unteamed illagers allied. Only the validated encounter roster decides here.
        if (!(enemy instanceof Pillager p)) return false;
        Encounter owner = SquadManager.get(level).owner(p);
        return e.hostile(owner) && (e.rival == null || owner.id.equals(e.rival))
                && level.isPositionEntityTicking(p.blockPosition());
    }

    /** Arena deployment alone is not first contact. A previously acquired lock may be replaced. */
    static boolean canRefreshRoster(Encounter e) {
        return !e.playerMode() && e.rival != null && (!e.arena || e.target != null);
    }

    /** A roster refresh can bind a live AI, never acquire an unseen player by membership alone. */
    static boolean replaceLost(Encounter e, Encounter enemy, UUID replacement, long now) {
        if (!canRefreshRoster(e) || !e.hostile(enemy) || !enemy.id.equals(e.rival)
                || replacement == null || !enemy.members.containsKey(replacement) || replacement.equals(e.target)) return false;
        e.engage(replacement, now);
        return replacement.equals(e.target);
    }

    /** When a target is lost, bind another live member by roster order, not by hidden position. */
    static void refresh(ServerLevel level, Encounter e, long now) {
        if (!canRefreshRoster(e) || resolve(level, e) != null) return;
        Encounter enemy = SquadManager.get(level).squads.get(e.rival);
        if (e.hostile(enemy)) {
            for (var replacement : candidates(level, e)) {
                var previous = e.target;
                var earlier = e.command;
                if (!replaceLost(e, enemy, replacement.getUUID(), now)) continue;
                TacticalTrace.target(level, e, previous, earlier, "roster_refresh");
                return;
            }
        }
        if (!e.arena) { // ArenaDirector arbitrates elimination before running the brains.
            var earlier = e.command;
            e.patrol();
            TacticalTrace.commandClear(level, e, earlier, "rival_missing");
            TacticalTrace.log(level, e, null, "PATROL", "reason", "rival_missing");
        } else if (e.hostile(enemy) && !enemy.humans.isEmpty()) {
            var earlier = e.command;
            e.loseArenaFocus();
            TacticalTrace.commandClear(level, e, earlier, "contact_lost");
        }
    }
}
