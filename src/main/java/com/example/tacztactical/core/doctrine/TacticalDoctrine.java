package com.example.tacztactical.core.doctrine;

import java.util.Optional;

/** Stable identifiers for configuration, commands and saved encounters. */
public enum TacticalDoctrine {
    LINE_INFANTRY("line_infantry"),
    ASSAULT("assault"),
    FIRE_SUPPORT("fire_support"),
    OVERWATCH("overwatch");

    private final String id;

    TacticalDoctrine(String id) { this.id = id; }

    public String id() { return id; }

    public static Optional<TacticalDoctrine> byId(String id) {
        if (id == null) return Optional.empty();
        String key = id.strip();
        for (TacticalDoctrine doctrine : values()) {
            if (doctrine.id.equalsIgnoreCase(key)) return Optional.of(doctrine);
        }
        return Optional.empty();
    }

    public static TacticalDoctrine defaultDoctrine() { return LINE_INFANTRY; }
}
