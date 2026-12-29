package com.example.tacztactical.core;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.ToIntBiFunction;

/** One per squad, server thread only. Feed confirmed hostile player hits in game-tick order.
 * One trigger id must cover all pellets, pierced targets and repeated damage callbacks. */
public final class HitTracker {
    public static final int DEFAULT_WINDOW_TICKS = 60;
    public static final Map<WeaponCategory, Integer> DEFAULT_THRESHOLDS = Map.of(
            WeaponCategory.CLOSE, 4, WeaponCategory.MID, 3, WeaponCategory.UNKNOWN, 3,
            WeaponCategory.SNIPER, 1, WeaponCategory.MACHINE_GUN, 5);

    public record Result(boolean counted, int hits, int threshold, boolean escalated) {
        public boolean effectiveThreat() { return hits >= threshold; }
    }

    private record Trigger(UUID player, long id) {}
    private record Target(UUID player, UUID member, WeaponCategory weapon) {}
    private record Hit(long tick, Target target) {}

    private final int windowTicks;
    private final ToIntBiFunction<WeaponCategory, Role> thresholds;
    private final LinkedHashMap<Trigger, Hit> shots = new LinkedHashMap<>();
    private final Map<Target, Integer> counts = new HashMap<>();
    private long lastTick;

    public HitTracker() { this(DEFAULT_WINDOW_TICKS, HitTracker::defaultThreshold); }

    public HitTracker(int windowTicks, ToIntBiFunction<WeaponCategory, Role> thresholds) {
        if (windowTicks < 1) throw new IllegalArgumentException("Invalid window");
        this.windowTicks = windowTicks;
        this.thresholds = Objects.requireNonNull(thresholds);
    }

    public static int defaultThreshold(WeaponCategory weapon, Role victim) {
        int base = DEFAULT_THRESHOLDS.get(weapon);
        return victim == Role.CAPTAIN ? Math.max(1, base - 1) : base;
    }

    public Result recordHit(UUID player, UUID member, Role role, WeaponCategory weapon, long triggerId, long tick) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(member);
        weapon = Objects.requireNonNullElse(weapon, WeaponCategory.UNKNOWN);
        int threshold = thresholds.applyAsInt(weapon, Objects.requireNonNull(role));
        if (threshold < 1) throw new IllegalArgumentException("Invalid threshold");
        expire(tick);
        var target = new Target(player, member, weapon);
        var trigger = new Trigger(player, triggerId);
        if (shots.putIfAbsent(trigger, new Hit(tick, target)) != null) {
            return new Result(false, counts.getOrDefault(target, 0), threshold, false);
        }
        int hits = counts.merge(target, 1, Integer::sum);
        return new Result(true, hits, threshold, hits == threshold);
    }

    /** Half-open lifetime: a hit at t is gone at t + windowTicks. Amortized O(1) per hit. */
    public void expire(long tick) {
        if (tick < lastTick) throw new IllegalArgumentException("Non-monotonic game time");
        lastTick = tick;
        while (!shots.isEmpty() && tick - shots.firstEntry().getValue().tick() >= windowTicks) {
            Target target = shots.pollFirstEntry().getValue().target();
            if (target != null) counts.computeIfPresent(target, (key, n) -> n > 1 ? n - 1 : null);
        }
    }

    /** Keep the trigger tombstone until expiry: killing the first target must not double count penetration. */
    public void removeMember(UUID member) {
        counts.keySet().removeIf(target -> target.member().equals(member));
        shots.replaceAll((trigger, hit) -> hit.target() != null && hit.target().member().equals(member)
                ? new Hit(hit.tick(), null) : hit);
    }

    public int activeCounters() { return counts.size(); }
}
