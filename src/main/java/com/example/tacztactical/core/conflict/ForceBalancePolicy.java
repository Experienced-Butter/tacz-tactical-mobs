package com.example.tacztactical.core.conflict;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WithdrawalPolicy;

import java.util.List;

/** Team orders only. Power is measured in healthy combatants, never damage multipliers. */
public final class ForceBalancePolicy {
    public static final double OVERMATCH = 2.0;
    public static final double PILLAGER_HP = 24, PLAYER_HP = 20;

    public enum Decision { HOLD, WITHDRAW_TEAM, LAST_STAND }
    public record Own(int alive, int losses, int critical, double meanHealth, double minHealth,
                      double power, boolean captainAlive) {}
    public record Enemy(int alive, double power) {}
    public record Recommendation(Decision decision, String reason, double ratio) {}

    private ForceBalancePolicy() {}

    /** Only living, accounted-for friendlies. Normalize weights so a healthy three always count as three. */
    public static Own measure(int initialSize, List<Role> roles, boolean leaderAlive, double... health) {
        if (roles.size() != health.length) throw new IllegalArgumentException("Mismatched roster");
        double sum = 0, min = 1, weighted = 0, weights = 0;
        int critical = 0;
        for (int i = 0; i < health.length; i++) {
            double h = health[i];
            if (!(h >= 0 && h <= 1)) throw new IllegalArgumentException("Invalid health fraction");
            double weight = switch (roles.get(i)) {
                case CAPTAIN -> 1.05;
                case MACHINE_GUNNER, SNIPER -> 1.03;
                default -> 1;
            };
            sum += h;
            min = Math.min(min, h);
            if (h <= WithdrawalPolicy.CRITICAL_HEALTH) critical++;
            weighted += weight * h;
            weights += weight;
        }
        int alive = health.length;
        return new Own(alive, Math.max(0, initialSize - alive), critical, sum / Math.max(1, alive), min,
                alive == 0 ? 0 : (weighted / weights) * alive, leaderAlive && roles.contains(Role.CAPTAIN));
    }

    /** Kills already contribute to damage; cap at the living headcount instead of subtracting them twice. */
    public static Enemy estimate(int initialSize, int alive, double inflictedDamage, boolean player) {
        if (alive < 0 || !Double.isFinite(inflictedDamage) || inflictedDamage < 0)
            throw new IllegalArgumentException("Invalid hostile estimate");
        int known = player ? Math.min(alive, 1) : alive;
        double remaining = player ? 1 - inflictedDamage / PLAYER_HP
                : Math.max(initialSize, known) - inflictedDamage / PILLAGER_HP;
        return new Enemy(known, Math.clamp(remaining, 0, known));
    }

    /** Breach, losses and isolated casualties inform local tactics, not permission to quit a fight. */
    public static Recommendation decide(Own own, Enemy enemy, boolean escapeRoute, boolean active) {
        double ratio = own.power > 0 ? enemy.power / own.power : 0;
        String reason;
        if (active) reason = "already_withdrawing";
        else if (!own.captainAlive || own.alive < WithdrawalPolicy.MIN_TEAM)
            return new Recommendation(Decision.HOLD, "no_command", ratio);
        else if (enemy.alive == 0 || enemy.power <= 0)
            return new Recommendation(Decision.HOLD, "no_enemy_power", ratio);
        else if (own.critical == own.alive) reason = "all_disabled";
        else if (ratio >= OVERMATCH) reason = "force_ratio";
        else return new Recommendation(Decision.HOLD, "can_fight", ratio);
        return escapeRoute ? new Recommendation(Decision.WITHDRAW_TEAM, reason, ratio)
                : new Recommendation(Decision.LAST_STAND, "unsafe_rear", ratio);
    }
}
