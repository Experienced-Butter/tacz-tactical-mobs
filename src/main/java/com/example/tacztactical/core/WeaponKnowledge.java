package com.example.tacztactical.core;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One observed player per observer or command network. At most one report per category. */
public final class WeaponKnowledge {
    public static final long DEFAULT_TTL_TICKS = 200;
    public static final double MIN_CONFIDENCE = 0.5;

    private final UUID player;
    private final long ttlTicks;
    private final EnumMap<WeaponCategory, WeaponObservation> reports = new EnumMap<>(WeaponCategory.class);

    public WeaponKnowledge(UUID player) { this(player, DEFAULT_TTL_TICKS); }

    public WeaponKnowledge(UUID player, long ttlTicks) {
        this.player = Objects.requireNonNull(player);
        if (ttlTicks <= 0) throw new IllegalArgumentException("TTL must be positive");
        this.ttlTicks = ttlTicks;
    }

    public void observe(WeaponObservation report) {
        if (!player.equals(report.player())) throw new IllegalArgumentException("Wrong player");
        reports.merge(report.weapon(), report, (a, b) -> newer(a, b) ? a : b);
    }

    private static boolean newer(WeaponObservation a, WeaponObservation b) {
        return a.tick() > b.tick() || (a.tick() == b.tick() && a.confidence() >= b.confidence());
    }

    /** Latest observed weapon; a newer low-confidence switch cancels certainty, not the history. */
    public WeaponCategory primary(long now) {
        WeaponObservation latest = null;
        for (var report : reports.values()) {
            if (report.validAt(now, ttlTicks) && (latest == null || newer(report, latest))) latest = report;
        }
        return latest == null || latest.confidence() < MIN_CONFIDENCE ? WeaponCategory.UNKNOWN : latest.weapon();
    }

    public Set<WeaponCategory> known(long now) {
        var result = EnumSet.noneOf(WeaponCategory.class);
        for (var report : reports.values()) {
            if (report.validAt(now, ttlTicks)) {
                result.add(report.confidence() >= MIN_CONFIDENCE ? report.weapon() : WeaponCategory.UNKNOWN);
            }
        }
        return Set.copyOf(result);
    }
}
