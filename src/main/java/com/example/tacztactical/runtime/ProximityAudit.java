package com.example.tacztactical.runtime;

import net.minecraft.server.level.ServerLevel;
import java.util.UUID;

/** Encounter-local trace only. Never retain entities, positions or a candidate across updates. */
final class ProximityAudit {
    static final class Scan {
        int pairs, near, hardPairs, linkedHard;
        double minimum = Double.POSITIVE_INFINITY;
        UUID witness, opponent;
        double distance, height;

        void distance(double squared, double dy) {
            if (!Double.isFinite(squared) || squared < 0 || !Double.isFinite(dy)) return;
            pairs++;
            minimum = Math.min(minimum, squared);
            if (CoverConflictDirector.shared(squared, dy, true, false)) near++;
        }

        void hard(UUID member, UUID rival, double squared, double dy, boolean linked) {
            if (!CoverConflictDirector.shared(squared, dy, false, true)) return;
            if (hardPairs == 0 || linked && linkedHard == 0) {
                witness = member;
                opponent = rival;
                distance = Math.sqrt(squared);
                height = dy;
            }
            hardPairs++;
            if (linked) linkedHard++;
        }

        String status(String gate) {
            if (pairs == 0) return "UNOBSERVED";
            if (near == 0) return "OUTSIDE_ENVELOPE";
            if (hardPairs == 0) return "NO_COMMON_HARD";
            if (!"OPEN".equals(gate)) return "COMMAND_BLOCKED";
            return linkedHard == 0 ? "OUT_OF_COMMAND_RANGE" : "LINKED_HARD";
        }
    }

    private long lastReport, updates, hardUpdates;
    private String lastStatus, lastGate;

    boolean due(long now, String status, String gate) {
        if (status.equals(lastStatus) && gate.equals(lastGate) && now >= lastReport && now - lastReport < 100)
            return false;
        lastReport = now;
        lastStatus = status;
        lastGate = gate;
        return true;
    }

    void publish(ServerLevel level, Encounter e, long now, Scan s, String gate) {
        updates++;
        if (s.hardPairs > 0) hardUpdates++;
        String status = s.status(gate);
        if (!due(now, status, gate)) return;
        TacticalTrace.log(level, e, s.witness == null ? null : e.members.get(s.witness),
                "PROXIMITY_SCAN", "gate", gate, "status", status,
                "updates", updates, "hardUpdates", hardUpdates, "pairs", s.pairs, "near", s.near,
                "hardPairs", s.hardPairs, "linkedHard", s.linkedHard,
                "minHorizontal", s.pairs == 0 ? null : Math.sqrt(s.minimum),
                "opponent", TacticalTrace.code(s.opponent), "hardHorizontal", s.witness == null ? null : s.distance,
                "hardDy", s.witness == null ? null : s.height);
    }
}
