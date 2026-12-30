package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;

/** Deployment only. Command and weapons are independent jobs; neither creates a new slot. */
public final class TacticalRoster {
    private TacticalRoster() {}

    public static List<Role> adapt(TacticalDoctrine doctrine, int players, int requestedSize,
                                   BattleEnvironment env, RandomGenerator random) {
        return adapt(DoctrinePlanner.plan(doctrine, players, requestedSize, random), env);
    }

    /** Input is a normal, tier-clamped DoctrinePlanner template, never a surviving roster. */
    public static List<Role> adapt(List<Role> template, BattleEnvironment env) {
        var roles = new ArrayList<>(template);
        int size = roles.size();
        if (size < 3) return List.copyOf(roles);
        if (size > SquadPlanner.MAX_SQUAD_SIZE || roles.get(0) != RIFLEMAN || roles.get(1) != ASSAULTER
                || roles.contains(BOUNTY_HUNTER)) throw new IllegalArgumentException("Expected standard squad template");
        if (size >= 5 && !roles.contains(CAPTAIN)) {
            // Preserve both anchors and any weapon specialist. Prefer spending a duplicate rifle slot.
            int slot = roles.lastIndexOf(RIFLEMAN);
            if (slot < 2) slot = roles.lastIndexOf(ASSAULTER);
            if (slot < 2) slot = roles.lastIndexOf(SHOTGUNNER);
            if (slot < 2) throw new IllegalArgumentException("Missing regular slot for captain");
            roles.remove(slot);
            roles.add(2, CAPTAIN);
        }
        if (env.kind() == OPEN) return List.copyOf(roles);

        boolean close = env.kind() == CLOSE;
        for (int i = 2; i < size; i++) {
            Role role = roles.get(i);
            if (role == SNIPER && (close || !env.reliableLane())
                    || role == MACHINE_GUNNER && (!env.reliableLane() || close && size < 7)) {
                roles.set(i, ASSAULTER);
            }
        }
        // A seven-person team with a proven lane budgets four of six non-command slots for CQB.
        int quota = (int) Math.ceil(EnvironmentTactics.cqbWeight(env) *
                (close && roles.contains(MACHINE_GUNNER) ? size - 1 : size));
        int mobile = (int) roles.stream().filter(r -> r.defaultWeapon() == WeaponCategory.CLOSE).count();
        for (int i = 2; i < size && mobile < quota; i++) {
            if (roles.get(i) != RIFLEMAN) continue;
            roles.set(i, roles.contains(SHOTGUNNER) ? ASSAULTER : SHOTGUNNER);
            mobile++;
        }
        if (close) {
            // Guarantee a breacher and keep at least two assaulters when there are three mobile slots.
            if (!roles.contains(SHOTGUNNER)) roles.set(roles.lastIndexOf(ASSAULTER), SHOTGUNNER);
            if (mobile >= 3 && roles.lastIndexOf(ASSAULTER) == 1) roles.set(roles.lastIndexOf(SHOTGUNNER), ASSAULTER);
        }
        return List.copyOf(roles);
    }
}
