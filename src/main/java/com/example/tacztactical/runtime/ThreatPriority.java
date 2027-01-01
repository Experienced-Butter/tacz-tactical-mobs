package com.example.tacztactical.runtime;

import java.util.List;
import java.util.UUID;

/** Distances in blocks. An aim choice grants neither a team order nor permission to fire. */
final class ThreatPriority {
    static final int MEMORY = 12;
    static final int EXIT = 26;
    private static final int HOLD = 16;

    private ThreatPriority() {}

    record Sample(double distance, long tick, boolean peripheral) {
        Sample(double distance, long tick) { this(distance, tick, false); }

        boolean fresh(long now) {
            return tick >= 0 && tick <= now && now - tick <= MEMORY && Double.isFinite(distance) && distance > 0;
        }
    }

    record Contact(UUID id, Sample sight, Sample earlier, boolean clear) {
        boolean confirmed(long now) {
            return earlier != null && earlier.fresh(now) && now - earlier.tick >= 2;
        }

        boolean closing(long now) {
            return confirmed(now) && earlier.distance - sight.distance >= .6;
        }

        boolean eligible(long now, double range) {
            return id != null && clear && sight != null && sight.fresh(now) && sight.tick == now
                    && sight.distance <= range && sight.distance <= EXIT;
        }
    }

    /** A fresh report can protect the original focus; it cannot create a contact. */
    static UUID choose(long now, double range, Sample focus, UUID held, long since, List<Contact> contacts) {
        double baseline = focus != null && focus.fresh(now) ? focus.distance : Double.POSITIVE_INFINITY;
        Contact current = null;
        for (Contact c : contacts) {
            if (c.eligible(now, range) && c.id.equals(held) && since >= 0 && since <= now
                    && c.sight.distance < baseline + 3) current = c;
        }
        Contact best = current;
        double score = Double.POSITIVE_INFINITY;
        for (Contact c : contacts) {
            if (!c.eligible(now, range) || c == current) continue;
            double distance = c.sight.distance;
            boolean closing = c.closing(now);
            if (distance > 12 && (!c.confirmed(now) || distance > (closing ? 24 : 20))) continue;
            // At point blank a first sight at 2 vs 6 blocks must not need motion history.
            // Keep the usual margin against similarly close targets and the existing hold below.
            if (distance + (distance <= 3 ? 2 : closing ? 3 : 5) > baseline) continue;
            if (current != null && (distance + 4 > current.sight.distance
                    || now - since < HOLD && !(distance <= 6 && current.sight.distance >= 12))) continue;
            double rank = distance - (closing ? 2 : 0);
            if (rank < score || rank == score && c.id.compareTo(best.id) < 0) {
                best = c;
                score = rank;
            }
        }
        return best == null ? null : best.id;
    }
}
