package com.example.tacztactical.runtime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.function.Predicate;

/** One pair of arena rosters, scoped to the match ticket. No entity references or saved player data. */
final class ArenaPlayers {
    enum Side {
        RED, BLUE;

        static Side parse(String word) {
            return "red".equalsIgnoreCase(word) ? RED : "blue".equalsIgnoreCase(word) ? BLUE : null;
        }
    }

    private final UUID ticket;
    private final Encounter red, blue;
    private boolean closed;
    private boolean joined;

    ArenaPlayers(UUID ticket, Encounter red, Encounter blue) {
        this.ticket = ticket;
        this.red = red;
        this.blue = blue;
    }

    boolean join(UUID match, UUID id, Side side) {
        if (closed || !ticket.equals(match) || id == null || side == null || !red.arena || !red.hostile(blue)
                || !red.id.equals(blue.rival) || !blue.id.equals(red.rival)
                || red.members.containsKey(id) || blue.members.containsKey(id)) return false;
        Encounter team = side == Side.RED ? red : blue;
        Encounter previous = owner(id);
        if (previous != null) return previous == team;
        joined = true;
        return team.humans.add(id);
    }

    Encounter owner(UUID id) {
        if (closed || id == null) return null;
        return red.humans.contains(id) ? red : blue.humans.contains(id) ? blue : null;
    }

    boolean leave(UUID id) {
        Encounter team = owner(id);
        return team != null && team.humans.remove(id);
    }

    void retain(Predicate<UUID> eligible) {
        red.humans.removeIf(eligible.negate());
        blue.humans.removeIf(eligible.negate());
    }

    void close() {
        closed = true;
        red.humans.clear();
        blue.humans.clear();
    }

    String summary() {
        if (!joined) return "";
        return " redPlayers=" + red.humans.size() + " bluePlayers=" + blue.humans.size()
                + " redPlayerKills=" + red.playerKills + " bluePlayerKills=" + blue.playerKills
                + " redPlayerDeaths=" + red.playerDeaths + " bluePlayerDeaths=" + blue.playerDeaths;
    }

    /** UUID lookup only in the current dimension, never request chunks or keep a stale respawn entity. */
    static ServerPlayer loaded(ServerLevel level, UUID id) {
        if (id == null || !(level.getEntity(id) instanceof ServerPlayer player) || player.level() != level
                || !player.isAlive() || player.isRemoved() || player.isCreative() || player.isSpectator()
                || player.getAbilities().invulnerable || level.getServer().getPlayerList().getPlayer(id) != player
                || !level.isPositionEntityTicking(player.blockPosition())) return null;
        return player;
    }
}
