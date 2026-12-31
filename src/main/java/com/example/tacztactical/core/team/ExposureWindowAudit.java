package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;

/** Read-only evidence after an empty peeks() result. Never returns a waypoint or permission. */
public final class ExposureWindowAudit {
    private ExposureWindowAudit() {}

    public enum Finding {
        HIDE_NOT_SAFE, UNKNOWN_CELL, SOLID_CELL, NOT_WALKABLE,
        PRIMARY_BLOCKED, PRIMARY_UNKNOWN, PRIMARY_CLEAR
    }

    /** Only the adjacent standing cell matters to a single-step sortie. A clear primary
     * eye ray says nothing about other threats, torso rays or actual firing permission. */
    public static Finding inspect(Field field, Foot hide, Assessment assessment, Side side, Point primary) {
        if (assessment.status() != Status.SAFE || assessment.face().isEmpty()) return Finding.HIDE_NOT_SAFE;
        var face = assessment.face().get();
        int sign = side == Side.LEFT ? 1 : -1;
        int x = hide.x() + sign * face.dz(), y = hide.y(), z = hide.z() - sign * face.dx();
        if (!field.known(x, y, z) || !field.known(x, y + 1, z)) return Finding.UNKNOWN_CELL;
        if (field.hard(x, y, z) || field.hard(x, y + 1, z)) return Finding.SOLID_CELL;
        var foot = new Foot(x, y, z);
        if (!field.walkable(foot)) return Finding.NOT_WALKABLE;
        return switch (CoverTactics.ray(field, foot.at(Stance.STANDING.eyeHeight), primary)) {
            case BLOCKED -> Finding.PRIMARY_BLOCKED;
            case UNKNOWN -> Finding.PRIMARY_UNKNOWN;
            case CLEAR -> Finding.PRIMARY_CLEAR;
        };
    }
}
