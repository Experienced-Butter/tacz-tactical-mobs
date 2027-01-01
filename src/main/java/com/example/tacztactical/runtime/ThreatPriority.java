package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.List;
import java.util.UUID;

/** Distances in blocks. An aim choice grants neither a team order nor permission to fire. */
final class ThreatPriority {
    static final int MEMORY = 12;
    static final int EXIT = 26;
    private static final int HOLD = 16;
    private static final int ASSAULT_BRAKE_RANGE = 14;
    private static final int FAR_MARGIN = 8;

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
        return chooseLocal(null, now, range, focus, held, since, contacts);
    }

    /** Only an unassigned assaulter gets the brake-window exception. Watch uses choose() above. */
    static UUID chooseLocal(Role role, long now, double range, Sample focus, UUID held, long since, List<Contact> contacts) {
        double baseline = focus != null && focus.fresh(now) ? focus.distance : Double.POSITIVE_INFINITY;
        Contact current = null;
        for (Contact c : contacts) {
            if (c.eligible(now, range) && c.id.equals(held) && since >= 0 && since <= now
                    && c.sight.distance < baseline + 3) current = c;
        }
        Contact best = current;
        boolean holding = current != null && now - since < HOLD;
        double score = Double.POSITIVE_INFINITY;
        for (Contact c : contacts) {
            if (!c.eligible(now, range) || c == current) continue;
            double distance = c.sight.distance;
            boolean closing = c.closing(now);
            // A clear frontal sight just outside 12 can start the normal aim on the first scan
            // after braking. Missing focus information is not evidence of a large distance gap.
            boolean assault = role == Role.ASSAULTER && !c.sight.peripheral && Double.isFinite(baseline)
                    && distance + FAR_MARGIN <= baseline && (c.earlier == null || !c.earlier.peripheral);
            boolean acquire = assault && current == null && distance <= ASSAULT_BRAKE_RANGE;
            if (!acquire && distance > 12 && (!c.confirmed(now) || distance > (closing ? 24 : 20))) continue;
            // At point blank a first sight at 2 vs 6 blocks must not need motion history.
            // Keep the usual margin against similarly close targets and the existing hold below.
            if (distance + (distance <= 3 ? 2 : closing ? 3 : 5) > baseline) continue;
            if (current != null) {
                // A single frame never breaks a live hold outside the existing point-blank rule.
                boolean rush = assault && distance <= 12 && closing && c.earlier.distance <= range
                        && distance + FAR_MARGIN <= current.sight.distance;
                if (distance + 4 > current.sight.distance || holding && !rush
                        && !(distance <= 6 && current.sight.distance >= 12)) continue;
            }
            // Closing already admitted a rush during HOLD. Do not also let its bonus
            // displace the original point-blank emergency at <= 6 blocks.
            double rank = distance - (closing && (!holding || distance <= 6) ? 2 : 0);
            if (rank < score || rank == score && c.id.compareTo(best.id) < 0) {
                best = c;
                score = rank;
            }
        }
        return best == null ? null : best.id;
    }
}
