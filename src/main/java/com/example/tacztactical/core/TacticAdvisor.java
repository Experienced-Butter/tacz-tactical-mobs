package com.example.tacztactical.core;

import java.util.Set;

/** Preferences only: never a fire authorization or a substitute for observed line of sight. */
public final class TacticAdvisor {
    public enum PeekRisk { NORMAL, CAUTIOUS, HIGH }

    public record Advice(double suppressionIntensity, PeekRisk peekRisk, int preferredRangeBlocks,
                         boolean keepDistance, boolean reposition, boolean alternateRifles) {
        public boolean denseSuppression() { return suppressionIntensity >= DENSE_THRESHOLD; }
        public boolean cautiousPeek() { return peekRisk != PeekRisk.NORMAL; }
    }

    public static final double DENSE_THRESHOLD = 0.8;
    public static final Advice CAUTIOUS_MID = new Advice(0.45, PeekRisk.CAUTIOUS, 20, false, false, false);
    public static final Advice MID = new Advice(0.5, PeekRisk.NORMAL, 20, false, false, false);
    public static final Advice AGAINST_CLOSE = new Advice(0.55, PeekRisk.NORMAL, 28, true, true, false);
    public static final Advice AGAINST_SNIPER = new Advice(0.9, PeekRisk.HIGH, 20, false, true, true);
    public static final Advice AGAINST_MG = new Advice(0.65, PeekRisk.CAUTIOUS, 20, false, true, true);

    private TacticAdvisor() {}

    public static Advice advise(WeaponCategory primary) {
        return primary == null ? CAUTIOUS_MID : advise(Set.of(primary));
    }

    public static Advice advise(Set<WeaponCategory> observed) {
        if (observed == null || observed.isEmpty()) return CAUTIOUS_MID;
        if (observed.contains(WeaponCategory.SNIPER)) return AGAINST_SNIPER;
        if (observed.contains(WeaponCategory.MACHINE_GUN)) return AGAINST_MG;
        if (observed.size() == 1 && observed.contains(WeaponCategory.CLOSE)) return AGAINST_CLOSE;
        return observed.contains(WeaponCategory.MID) && !observed.contains(WeaponCategory.UNKNOWN) ? MID : CAUTIOUS_MID;
    }
}
