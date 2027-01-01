package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.TacticalRoster;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.SquadCapacity.LARGE_BATTLE;

/** Fix both site sizes before surveying; only automatic large teams need the resulting terrain to pick roles. */
final class ArenaComposition {
    enum Mode { LEGACY, LARGE, CUSTOM }
    record Teams(List<Role> red, List<Role> blue) {
        Teams {
            red = List.copyOf(red);
            blue = List.copyOf(blue);
            if (red.isEmpty() || red.size() != blue.size()) {
                throw new IllegalArgumentException("双方须非空且人数相同：红方 " + red.size() + "，蓝方 " + blue.size());
            }
        }
    }
    record Plan(Teams templates, Teams roles, String warning) {}
    private interface Templates { Teams forSite(BattleEnvironment environment); }

    final Mode mode;
    final int size;
    private final Templates templates;

    private ArenaComposition(Mode mode, int size, Templates templates) {
        if (size < 1 || size > LARGE_BATTLE.maximum()) throw new IllegalArgumentException("每队应为 1..12 人");
        this.mode = mode;
        this.size = size;
        this.templates = templates;
    }

    static ArenaComposition legacy(TacticalDoctrine red, TacticalDoctrine blue, int players, int requested,
                                   RandomGenerator random) {
        var pair = new Teams(SquadDeployment.roles(red, players, requested, null, random),
                SquadDeployment.roles(blue, players, requested, null, random));
        return new ArenaComposition(Mode.LEGACY, pair.red.size(), env -> pair);
    }

    static ArenaComposition large(TacticalDoctrine red, TacticalDoctrine blue, int players, int size,
                                  RandomGenerator random) {
        if (players < 1 || players > 64) throw new IllegalArgumentException("players 应为 1..64");
        return new ArenaComposition(Mode.LARGE, size, env -> {
            // A nominally open site without reliable cross-site rays is not a sniper lane.
            var terrain = new SquadPlanner.Terrain(env.kind() != EnvironmentKind.OPEN,
                    env.reliableLane() && env.kind() != EnvironmentKind.CLOSE, env.reliableLane());
            return new Teams(DoctrinePlanner.plan(LARGE_BATTLE, red, players, size, terrain, random),
                    DoctrinePlanner.plan(LARGE_BATTLE, blue, players, size, terrain, random));
        });
    }

    static final String USAGE = "custom <红方名单> <蓝方名单>，例如 custom CAPTAIN,SNIPER:2 CAPTAIN,MACHINE_GUNNER:2";

    static ArenaComposition custom(String input) {
        String[] specs = input.strip().split("\\s+", 3);
        if (specs.length != 2) throw new IllegalArgumentException("需要两份名单，名单内部不能有空格");
        var pair = new Teams(parse("红方", specs[0]), parse("蓝方", specs[1]));
        return new ArenaComposition(Mode.CUSTOM, pair.red.size(), env -> pair);
    }

    private static List<Role> parse(String side, String spec) {
        var counts = new EnumMap<Role, Integer>(Role.class);
        int total = 0;
        for (String item : spec.split(",", -1)) {
            String[] parts = item.split(":", -1);
            if (parts[0].isEmpty()) throw new IllegalArgumentException(side + "有空角色");
            Role role;
            try {
                role = Role.valueOf(parts[0].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException(side + "未知角色：" + parts[0]);
            }
            if (role == BOUNTY_HUNTER) throw new IllegalArgumentException(side + "不能编入 BOUNTY_HUNTER");
            if (parts.length > 2 || parts.length == 2 && !parts[1].matches("[1-9][0-9]?")) {
                throw new IllegalArgumentException(side + role + " 数量应为 1..12 的正整数");
            }
            int count = parts.length == 1 ? 1 : Integer.parseInt(parts[1]);
            total += count;
            if (total > LARGE_BATTLE.maximum()) throw new IllegalArgumentException(side + "超出 12 人上限");
            counts.merge(role, count, Integer::sum);
        }
        if (counts.getOrDefault(CAPTAIN, 0) != 1) throw new IllegalArgumentException(side + "须恰好 1 名 CAPTAIN");
        return SquadPlanner.compose(LARGE_BATTLE, counts);
    }

    Plan resolve(BattleEnvironment env) {
        var pair = templates.forSite(env);
        var roles = new Teams(adapt(pair.red, env), adapt(pair.blue, env));
        if (roles.red.size() != size) throw new IllegalStateException("Roster changed size after site selection");
        String warning = "";
        if (mode == Mode.CUSTOM && (constrained(roles.red, env) || constrained(roles.blue, env))) {
            warning = env.kind() + " 环境可能缺乏专家射界，已保留指定名单。";
        }
        return new Plan(pair, roles, warning);
    }

    private List<Role> adapt(List<Role> team, BattleEnvironment env) {
        return mode == Mode.LEGACY ? TacticalRoster.adaptForLargeBattle(team, env)
                : TacticalRoster.adaptForLargeBattle(LARGE_BATTLE, team, env);
    }

    private static boolean constrained(List<Role> roles, BattleEnvironment env) {
        return roles.contains(SNIPER) && (env.kind() == EnvironmentKind.CLOSE || !env.reliableLane())
                || roles.contains(MACHINE_GUNNER) && !env.reliableLane();
    }

    static String summary(List<Role> roles) {
        var counts = new EnumMap<Role, Integer>(Role.class);
        roles.forEach(role -> counts.merge(role, 1, Integer::sum));
        return counts.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(","));
    }
}
