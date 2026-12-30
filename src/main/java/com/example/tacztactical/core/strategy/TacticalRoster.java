package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;

import java.util.ArrayList;
import java.util.Collections;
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

    public static List<Role> adaptForLargeBattle(TacticalDoctrine doctrine, int players, int requestedSize,
                                                 BattleEnvironment env, RandomGenerator random) {
        return adaptForLargeBattle(DoctrinePlanner.plan(doctrine, players, requestedSize, random), env);
    }

    /** Reserve one gunner at deployment, even in dense cover. Decide by actual, not requested, size. */
    public static List<Role> adaptForLargeBattle(List<Role> template, BattleEnvironment env) {
        if (template.size() <= 5) return adapt(template, env);

        // Reuse validation and captain selection without the legacy terrain conversion of MG slots.
        var roles = new ArrayList<>(adapt(template, BattleEnvironment.of(OPEN)));
        Collections.swap(roles, 2, roles.indexOf(CAPTAIN));
        var flexible = roles.subList(3, roles.size());
        int gunner = flexible.indexOf(MACHINE_GUNNER);
        for (int i = 0; i < flexible.size(); i++) {
            Role role = flexible.get(i);
            if (role == CAPTAIN || role == MACHINE_GUNNER && i != gunner) flexible.set(i, RIFLEMAN);
        }
        if (gunner < 0) flexible.set(gunnerSlot(flexible), MACHINE_GUNNER);

        boolean close = env.kind() == CLOSE;
        if (close || !env.reliableLane()) Collections.replaceAll(flexible, SNIPER, ASSAULTER);
        if (env.kind() == OPEN) return List.copyOf(roles);

        // In CLOSE every slot outside the rifle/captain/MG base is mobile. BROKEN still aims for 40%
        // when feasible, without displacing an existing sniper on a reliable lane.
        int quota = close ? roles.size() - 3 : (int) Math.ceil(EnvironmentTactics.cqbWeight(env) * roles.size());
        int mobile = Collections.frequency(roles, ASSAULTER) + Collections.frequency(roles, SHOTGUNNER);
        for (int i = 0; i < flexible.size() && mobile < quota; i++) {
            if (flexible.get(i) != RIFLEMAN) continue;
            flexible.set(i, flexible.contains(SHOTGUNNER) ? ASSAULTER : SHOTGUNNER);
            mobile++;
        }
        if (close) {
            if (!flexible.contains(SHOTGUNNER)) flexible.set(flexible.lastIndexOf(ASSAULTER), SHOTGUNNER);
            if (!flexible.contains(ASSAULTER)) flexible.set(flexible.lastIndexOf(SHOTGUNNER), ASSAULTER);
        }
        return List.copyOf(roles);
    }

    private static int gunnerSlot(List<Role> flexible) {
        if (flexible.contains(RIFLEMAN)) return flexible.lastIndexOf(RIFLEMAN);
        if (flexible.contains(ASSAULTER)) return flexible.lastIndexOf(ASSAULTER);
        if (Collections.frequency(flexible, SHOTGUNNER) > 1) return flexible.lastIndexOf(SHOTGUNNER);
        // Only a nonstandard template with repeated snipers can reach this point.
        return flexible.lastIndexOf(SNIPER);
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
