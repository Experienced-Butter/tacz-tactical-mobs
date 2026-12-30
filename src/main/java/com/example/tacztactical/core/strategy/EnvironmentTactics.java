package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.doctrine.DoctrineProfile;

import static com.example.tacztactical.core.strategy.EnvironmentKind.*;

/** Positioning preferences, never authorization to move, see or fire. */
public final class EnvironmentTactics {
    private EnvironmentTactics() {}

    public static int preferredRange(DoctrineProfile profile, Role role, BattleEnvironment env) {
        int doctrine = Math.max(1, (int) Math.round(profile.preferredRangeBlocks()));
        if (env.kind() == OPEN) return doctrine;
        boolean close = env.kind() == CLOSE;
        return switch (role) {
            case SHOTGUNNER -> close ? 5 : 6;
            case ASSAULTER -> close ? 7 : 9;
            case RIFLEMAN, CAPTAIN -> close ? Math.clamp((doctrine + 12) / 3 + 2, 10, 16) : Math.min(doctrine, 21);
            case MACHINE_GUNNER -> close ? (env.reliableLane() ? 16 : 12) : 22;
            case SNIPER, BOUNTY_HUNTER -> close ? 18 : 28;
        };
    }

    /** OPEN retains the existing GunnerBrain blend. A close threat cannot force a 28-block forest standoff. */
    public static int preferredRange(DoctrineProfile profile, Role role, BattleEnvironment env, TacticAdvisor.Advice advice) {
        if (env.kind() == OPEN) {
            int range = (int) Math.round((2 * profile.preferredRangeBlocks() + advice.preferredRangeBlocks()) / 3);
            return advice.keepDistance() ? Math.max(range, advice.preferredRangeBlocks()) : range;
        }
        int range = preferredRange(profile, role, env);
        if (!advice.keepDistance() || acceptsCloseEnemy(role, env)) return range;
        return Math.max(range, env.kind() == CLOSE ? 14 : 18);
    }

    public static double cqbWeight(BattleEnvironment env) {
        return switch (env.kind()) {
            case OPEN -> .25;
            case BROKEN -> .40;
            case CLOSE -> .60;
        };
    }

    /** Relative suitability in [0,1], not a spawn probability or damage modifier. */
    public static double roleValue(Role role, BattleEnvironment env) {
        return switch (role) {
            case ASSAULTER, SHOTGUNNER -> switch (env.kind()) {
                case CLOSE -> 1;
                case BROKEN -> .80;
                case OPEN -> role == Role.ASSAULTER ? .65 : .45;
            };
            case RIFLEMAN, CAPTAIN -> env.kind() == CLOSE ? .72 : .90;
            case MACHINE_GUNNER -> !env.reliableLane() ? .15 : env.kind() == CLOSE ? .80 : .95;
            case SNIPER, BOUNTY_HUNTER -> env.kind() == CLOSE ? 0 : env.kind() == OPEN ? 1 : env.reliableLane() ? .70 : .20;
        };
    }

    public static boolean shouldPush(Role role, BattleEnvironment env, DoctrineProfile profile) {
        return role == Role.SHOTGUNNER || role == Role.ASSAULTER && (env.kind() == CLOSE
                || profile.aggression() >= .75 || env.kind() == BROKEN && profile.aggression() >= .45);
    }

    public static boolean acceptsCloseEnemy(Role role, BattleEnvironment env) {
        return role.defaultWeapon() == WeaponCategory.CLOSE && env.kind() != OPEN;
    }
}
