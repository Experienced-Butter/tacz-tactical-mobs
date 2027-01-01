package com.example.tacztactical.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;

/** Pure encounter-start snapshot. Never call this to replenish an ongoing fight. */
public final class SquadPlanner {
    public static final int SPECIAL_MIN_PLAYERS = 3;
    public static final int MAX_PLAYER_TIER = 4;
    public static final int MAX_SQUAD_SIZE = 7;
    public static final int LARGE_BATTLE_SIZE = SquadCapacity.LARGE_BATTLE.maximum();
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

    /**
     * Mode-aware planning entry point. The legacy mode deliberately delegates to the old method so
     * its tier caps, role order and deterministic output remain unchanged.
     */
    public static List<Role> plan(SquadCapacity capacity, int requestedSize, Terrain terrain,
                                  Role preferredSpecial) {
        Objects.requireNonNull(capacity, "capacity");
        if (capacity == SquadCapacity.LEGACY) {
            return plan(MAX_PLAYER_TIER, requestedSize, terrain, preferredSpecial);
        }
        return planLargeBattle(requestedSize, terrain, preferredSpecial);
    }

    /** Exact-size 1..12 arena template with one and only one captain. */
    public static List<Role> planLargeBattle(int requestedSize, Terrain terrain, Role preferredSpecial) {
        if (requestedSize < 1 || requestedSize > LARGE_BATTLE_SIZE) {
            throw new IllegalArgumentException("Large-battle squad size must be in 1..12: " + requestedSize);
        }
        Terrain site = terrain == null ? Terrain.UNKNOWN : terrain;
        List<Role> members = new ArrayList<>(requestedSize);
        members.add(CAPTAIN);
        while (members.size() < requestedSize) {
            members.add(largeBattleRole(members.size(), site, preferredSpecial));
        }
        return List.copyOf(members);
    }

    /**
     * Validates and materializes an explicit multiset. Captain is always first and must occur once;
     * regular and expert roles may repeat. Bounty hunters are intentionally kept on their solo path.
     */
    public static List<Role> compose(SquadCapacity capacity, Map<Role, Integer> counts) {
        Objects.requireNonNull(capacity, "capacity");
        Objects.requireNonNull(counts, "counts");
        int total = 0;
        int captains = 0;
        for (var entry : counts.entrySet()) {
            Role role = entry.getKey();
            Integer count = entry.getValue();
            if (role == null || count == null || count < 0) {
                throw new IllegalArgumentException("Role counts must use known non-negative roles");
            }
            if (role == BOUNTY_HUNTER && count > 0) {
                throw new IllegalArgumentException("Bounty hunters cannot be squad members");
            }
            if (role == CAPTAIN) captains = count;
            total = Math.addExact(total, count);
        }
        if (total < 1 || total > capacity.maximum()) {
            throw new IllegalArgumentException("Composition size must be in 1.." + capacity.maximum() + ": " + total);
        }
        if (captains != 1) {
            throw new IllegalArgumentException("A squad composition requires exactly one CAPTAIN");
        }

        List<Role> roles = new ArrayList<>(total);
        roles.add(CAPTAIN);
        for (Role role : Role.values()) {
            if (role == CAPTAIN || role == BOUNTY_HUNTER) continue;
            int count = counts.getOrDefault(role, 0);
            for (int i = 0; i < count; i++) roles.add(role);
        }
        return List.copyOf(roles);
    }

    /** Seeded ordering variant for callers that want a reproducible slot order without changing counts. */
    public static List<Role> compose(SquadCapacity capacity, Map<Role, Integer> counts, long seed) {
        List<Role> base = compose(capacity, counts);
        if (base.size() < 3) return base;
        List<Role> tail = new ArrayList<>(base.subList(1, base.size()));
        Collections.shuffle(tail, new Random(seed));
        List<Role> shuffled = new ArrayList<>(base.size());
        shuffled.add(CAPTAIN);
        shuffled.addAll(tail);
        return List.copyOf(shuffled);
    }

    public static List<Role> compose(SquadCapacity capacity, EnumMap<Role, Integer> counts) {
        return compose(capacity, (Map<Role, Integer>) counts);
    }

    private static Role largeBattleRole(int slot, Terrain site, Role preferredSpecial) {
        // Stable slots provide several baseline ratios as size grows; terrain only gates experts.
        if (slot == 6 && site.firingLane() && (preferredSpecial == null || preferredSpecial == MACHINE_GUNNER)) {
            return MACHINE_GUNNER;
        }
        if (slot == 8 && site.longSightline() && (preferredSpecial == null || preferredSpecial == SNIPER)) {
            return SNIPER;
        }
        if (slot == 10 && site.firingLane() && preferredSpecial == MACHINE_GUNNER) {
            return MACHINE_GUNNER;
        }
        return switch (slot) {
            case 1 -> RIFLEMAN;
            case 2 -> ASSAULTER;
            case 3 -> RIFLEMAN;
            case 4 -> site.coveredApproach() ? SHOTGUNNER : RIFLEMAN;
            case 5 -> RIFLEMAN;
            case 6 -> ASSAULTER;
            case 7 -> ASSAULTER;
            case 8 -> ASSAULTER;
            case 9 -> RIFLEMAN;
            case 10 -> ASSAULTER;
            case 11 -> site.longSightline() ? SNIPER : RIFLEMAN;
            default -> RIFLEMAN;
        };
    }
}
