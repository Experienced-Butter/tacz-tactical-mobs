package com.example.tacztactical.core.doctrine;

import java.util.EnumMap;
import java.util.Map;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;

public final class DoctrineCatalog {
    private static final Map<TacticalDoctrine, DoctrineProfile> PROFILES = Map.of(
            LINE_INFANTRY, new DoctrineProfile(LINE_INFANTRY, 4.0, .45, .55, .60, .35, 22, CAPTAIN),
            ASSAULT, new DoctrineProfile(ASSAULT, 2.0, .90, .25, .35, .40, 10, CAPTAIN),
            FIRE_SUPPORT, new DoctrineProfile(FIRE_SUPPORT, 2.0, .35, .70, .95, .25, 26, MACHINE_GUNNER),
            OVERWATCH, new DoctrineProfile(OVERWATCH, 1.5, .25, .85, .55, .85, 36, SNIPER));
    private static final Map<TacticalDoctrine, Double> DEFAULT_WEIGHTS;

    static {
        var weights = new EnumMap<TacticalDoctrine, Double>(TacticalDoctrine.class);
        PROFILES.forEach((doctrine, profile) -> weights.put(doctrine, profile.defaultWeight()));
        DEFAULT_WEIGHTS = Map.copyOf(weights);
    }

    private DoctrineCatalog() {}

    public static DoctrineProfile profile(TacticalDoctrine doctrine) {
        return PROFILES.get(doctrine == null ? defaultDoctrine() : doctrine);
    }

    public static Map<TacticalDoctrine, DoctrineProfile> profiles() { return PROFILES; }

    public static Map<TacticalDoctrine, Double> defaultWeights() { return DEFAULT_WEIGHTS; }
}
