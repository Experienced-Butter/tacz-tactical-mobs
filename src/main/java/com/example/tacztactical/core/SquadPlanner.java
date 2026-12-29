package com.example.tacztactical.core;

import java.util.ArrayList;
import java.util.List;

import static com.example.tacztactical.core.Role.*;

/** Pure encounter-start snapshot. Never call this to replenish an ongoing fight. */
public final class SquadPlanner {
    public static final int SPECIAL_MIN_PLAYERS = 3;
    public static final int MAX_PLAYER_TIER = 4;
    public static final int MAX_SQUAD_SIZE = 7;
    public static final List<Integer> DEFAULT_SIZES = List.of(0, 2, 3, 4, 5);
    public static final List<Integer> MIN_SIZES = List.of(0, 1, 3, 4, 5);
    public static final List<Integer> MAX_SIZES = List.of(0, 2, 4, 5, MAX_SQUAD_SIZE);

    public record Terrain(boolean coveredApproach, boolean longSightline, boolean firingLane) {
        public static final Terrain UNKNOWN = new Terrain(false, false, false);
    }

    private SquadPlanner() {}

    public static List<Role> plan(int players) {
        int tier = Math.clamp(players, 0, MAX_PLAYER_TIER);
        return plan(tier, DEFAULT_SIZES.get(tier), Terrain.UNKNOWN, CAPTAIN);
    }

    /** Requested size is clamped to the tier. Null/unsupported preferences never spawn an elite. */
    public static List<Role> plan(int players, int requestedSize, Terrain terrain, Role preferredSpecial) {
        int tier = Math.clamp(players, 0, MAX_PLAYER_TIER);
        if (tier == 0) return List.of();
        int size = Math.clamp(requestedSize, MIN_SIZES.get(tier), MAX_SIZES.get(tier));
        Terrain site = terrain == null ? Terrain.UNKNOWN : terrain;
        List<Role> members = new ArrayList<>(size);
        members.add(RIFLEMAN);
        if (size >= 2) members.add(ASSAULTER);
        if (size >= 3) members.add(RIFLEMAN);
        if (size >= 4) members.add(site.coveredApproach() ? SHOTGUNNER : RIFLEMAN);
        if (tier >= SPECIAL_MIN_PLAYERS && size >= 5) {
            if (preferredSpecial == CAPTAIN) members.add(2, CAPTAIN);
            else if (preferredSpecial == SNIPER && site.longSightline()) members.add(SNIPER);
            else if (preferredSpecial == MACHINE_GUNNER && site.firingLane()) members.add(MACHINE_GUNNER);
            else members.add(ASSAULTER);
        }
        if (size >= 6) members.add(members.getLast() == ASSAULTER ? RIFLEMAN : ASSAULTER);
        if (size >= 7) members.add(RIFLEMAN);
        return List.copyOf(members);
    }
}
