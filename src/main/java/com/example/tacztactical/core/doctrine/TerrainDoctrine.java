package com.example.tacztactical.core.doctrine;

import com.example.tacztactical.core.strategy.EnvironmentKind;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;

/** Natural patrols only. Terrain biases the draw; it never grants a specialist slot. */
public final class TerrainDoctrine {
    public static final int LOCAL_RAYS = 8;
    private static final Map<EnvironmentKind, Map<TacticalDoctrine, Double>> AFFINITY = Map.of(
            CLOSE, Map.of(LINE_INFANTRY, 1.5, ASSAULT, 3.5, FIRE_SUPPORT, .6, OVERWATCH, .25),
            BROKEN, Map.of(LINE_INFANTRY, 1.6, ASSAULT, 1.4, FIRE_SUPPORT, 1.3, OVERWATCH, 1.1),
            OPEN, Map.of(LINE_INFANTRY, 1.0, ASSAULT, .4, FIRE_SUPPORT, 2.1, OVERWATCH, 3.0));

    private TerrainDoctrine() {}

    /** Require independent local and formation evidence: a single ridge may block every lane. */
    public static Optional<EnvironmentKind> assess(int clearRays, int lanes, int size, boolean longSight) {
        if (clearRays < 0 || clearRays > LOCAL_RAYS || size <= 0 || lanes < 0 || lanes > size
                || (longSight && lanes == 0)) return Optional.empty();
        if (clearRays <= 2 && 2L * lanes <= size) return Optional.of(CLOSE);
        if (clearRays >= 6 && lanes >= 2 && 2L * lanes >= size && longSight) return Optional.of(OPEN);
        return Optional.of(BROKEN);
    }

    public static Map<TacticalDoctrine, Double> adjustedWeights(Map<TacticalDoctrine, Double> base,
                                                                EnvironmentKind kind) {
        return scale(base, kind == null ? null : AFFINITY.get(kind));
    }

    /** Like DoctrineSelection: missing keys inherit, explicit invalid weights disable. */
    static Map<TacticalDoctrine, Double> scale(Map<TacticalDoctrine, Double> base,
                                               Map<TacticalDoctrine, Double> multipliers) {
        var defaults = DoctrineCatalog.defaultWeights();
        var result = new EnumMap<TacticalDoctrine, Double>(TacticalDoctrine.class);
        double largest = 0;
        for (var doctrine : TacticalDoctrine.values()) {
            Double weight = base == null ? defaults.get(doctrine) : base.getOrDefault(doctrine, defaults.get(doctrine));
            double valid = weight != null && Double.isFinite(weight) && weight > 0 ? weight : 0;
            result.put(doctrine, valid);
            largest = Math.max(largest, valid);
        }
        // Rescale only at floating-point extremes, keeping ordinary trace weights in config units.
        double divisor = largest > Double.MAX_VALUE / 4 || (largest > 0 && largest < Double.MIN_NORMAL * 4)
                ? largest : 1;
        result.replaceAll((doctrine, weight) -> {
            if (weight == 0) return 0.0;
            Double m = multipliers == null ? null : multipliers.get(doctrine);
            double factor = m != null && Double.isFinite(m) && m > 0 ? Math.clamp(m, .25, 4.0) : 1;
            return Math.max(Double.MIN_VALUE, weight / divisor * factor);
        });
        return Collections.unmodifiableMap(result);
    }
}
