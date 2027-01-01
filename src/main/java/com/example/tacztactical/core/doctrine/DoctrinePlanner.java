package com.example.tacztactical.core.doctrine;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCapacity;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.SquadPlanner.Terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

import static com.example.tacztactical.core.Role.*;

/** Plans a single encounter-start roster. Never use it to refill an active squad. */
public final class DoctrinePlanner {
    private static final Terrain UNRESTRICTED = new Terrain(true, true, true);

    private DoctrinePlanner() {}

    /** Candidate template for an arena or a caller selecting a suitable site afterwards. */
    public static List<Role> plan(TacticalDoctrine doctrine, int players, int requestedSize,
                                  RandomGenerator random) {
        return plan(doctrine, players, requestedSize, UNRESTRICTED, random);
    }

    /** Site-aware deployment: pass UNKNOWN or null when no terrain survey is available. */
    public static List<Role> plan(TacticalDoctrine doctrine, int players, int requestedSize,
                                  Terrain terrain, RandomGenerator random) {
        if (players <= 0) return List.of();
        int tier = Math.min(players, SquadPlanner.MAX_PLAYER_TIER);
        int size = requestedSize <= 0 ? SquadPlanner.DEFAULT_SIZES.get(tier) : requestedSize;
        Terrain site = terrain == null ? Terrain.UNKNOWN : terrain;
        DoctrineProfile profile = DoctrineCatalog.profile(doctrine);
        Role preference = profile.specialPreference();
        // Allow regular-only variants even when the budget and site both support a specialist.
        if (tier >= SquadPlanner.SPECIAL_MIN_PLAYERS && !chance(random, .80)) preference = null;

        // The core owns size clamping, the single specialist slot, terrain gates and captain position.
        var members = new ArrayList<>(SquadPlanner.plan(tier, size, site, preference));
        int regular = 0;
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).isSpecial()) continue;
            ++regular;
            // Preserve the initial rifleman and mobile escort, including the solo-player template.
            if (regular <= 2) continue;
            members.set(i, regularRole(profile, regular, site.coveredApproach(), random));
        }
        return List.copyOf(members);
    }

    /** Mode-aware strategy entry point; legacy callers retain the original tier-clamped behavior. */
    public static List<Role> plan(SquadCapacity capacity, TacticalDoctrine doctrine, int players,
                                  int requestedSize, Terrain terrain, RandomGenerator random) {
        if (capacity == null || capacity == SquadCapacity.LEGACY) {
            return plan(doctrine, players, requestedSize, terrain, random);
        }
        if (players <= 0) return List.of();
        if (requestedSize < 1 || requestedSize > capacity.maximum()) {
            throw new IllegalArgumentException("Large-battle squad size must be in 1.."
                    + capacity.maximum() + ": " + requestedSize);
        }
        Terrain site = terrain == null ? Terrain.UNKNOWN : terrain;
        DoctrineProfile profile = DoctrineCatalog.profile(doctrine);
        // The profile selects the first expert slot, while terrain gates whether that slot exists.
        var members = new ArrayList<>(SquadPlanner.plan(capacity, requestedSize, site, profile.specialPreference()));
        int regular = 0;
        for (int i = 0; i < members.size(); i++) {
            Role role = members.get(i);
            if (role == CAPTAIN || role.isSpecial()) continue;
            ++regular;
            if (regular <= 2) continue;
            members.set(i, regularRole(profile, regular, site.coveredApproach(), random));
        }
        return List.copyOf(members);
    }

    /** Explicit large-battle alias for callers that do not need to name the capacity enum. */
    public static List<Role> planLargeBattle(TacticalDoctrine doctrine, int requestedSize,
                                             Terrain terrain, RandomGenerator random) {
        return plan(SquadCapacity.LARGE_BATTLE, doctrine, requestedSize, requestedSize, terrain, random);
    }

    private static Role regularRole(DoctrineProfile profile, int slot, boolean cover, RandomGenerator random) {
        return switch (profile.doctrine()) {
            case LINE_INFANTRY -> {
                if (slot == 4 && cover && chance(random, .60)) yield SHOTGUNNER;
                yield slot >= 5 && chance(random, profile.reconBias()) ? ASSAULTER : RIFLEMAN;
            }
            case ASSAULT -> {
                if (slot == 3 && cover) yield SHOTGUNNER;
                if (slot == 5 && cover && chance(random, .45)) yield SHOTGUNNER;
                yield chance(random, profile.aggression()) ? ASSAULTER : RIFLEMAN;
            }
            case FIRE_SUPPORT -> {
                if (slot == 4 && cover) yield SHOTGUNNER;
                yield slot == 5 && chance(random, profile.reconBias()) ? ASSAULTER : RIFLEMAN;
            }
            case OVERWATCH -> slot % 2 == 0 && chance(random, profile.reconBias()) ? ASSAULTER : RIFLEMAN;
        };
    }

    /** With no RNG return the more likely variant, without shared mutable random state. */
    private static boolean chance(RandomGenerator random, double probability) {
        return (random == null ? .5 : random.nextDouble()) < probability;
    }
}
