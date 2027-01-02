package com.example.tacztactical.runtime;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Per arena side. Navigation hints only: never written back to perception, aim or cover. */
final class EndgameSearch {
    static final int MEMORY = 6 * StalemateBreaker.QUIET;
    record Lead(Vec3 point, String source) {}
    private UUID opponent;
    private long at = -1, since = -1;
    private Lead history;

    void reset() {
        opponent = null;
        at = since = -1;
        history = null;
    }

    // Keep the actual sample time across target changes, not the time we last read the sample.
    void observe(Encounter e, long now) {
        if (!Objects.equals(opponent, e.rival) || now < since) reset();
        opponent = e.rival;
        if (since < 0) since = now;
        if (e.seenAt < 0 || e.seenAt <= at || e.seenAt > now || now - e.seenAt > MEMORY) return;
        if (e.lastSeen == null && e.clue == null) return;
        at = e.seenAt;
        history = e.lastSeen != null ? new Lead(e.lastSeen, "HISTORY") : new Lead(e.clue, "SECTOR");
    }

    static boolean opponent(Encounter e, Encounter rival) {
        return e.hostile(rival) && rival.id.equals(e.rival) && !rival.withdrawn
                && (!rival.members.isEmpty() || !rival.humans.isEmpty());
    }

    Lead lead(Encounter e, Encounter rival, long now) {
        if (!StalemateBreaker.fighting(e) || rival != null && !opponent(e, rival)) return null;
        Vec3 report = SniperPositioner.report(e, now);
        if (report != null) return new Lead(report, "REPORT");
        Vec3 recent = StalemateBreaker.direction(e, now);
        if (recent != null) return new Lead(recent, "RECENT");
        if (history != null && Objects.equals(opponent, e.rival) && now >= at && now - at <= MEMORY) return history;
        return rival == null || rival.anchor.subtract(e.anchor).horizontalDistanceSqr() < 1
                ? null : new Lead(rival.anchor, "DEPLOYMENT");
    }

    boolean cold(Encounter e, long now) {
        long start = Math.max(since, Math.max(e.lastHitAt, e.lastIncomingHitAt));
        return since >= 0 && now - start >= StalemateBreaker.QUIET - 1 && SniperPositioner.report(e, now) == null;
    }

    // Once the search locus itself is reached there is no forward cone left. Continue around
    // its perimeter, rather than ordering short steps back and forth through its center.
    static Lead approach(Vec3 home, Vec3 here, Lead lead, int slot, int leg) {
        if (lead == null || lead.source.equals("REPORT") || lead.point.subtract(here).horizontalDistanceSqr() >= 64)
            return lead;
        var axis = lead.point.subtract(home).multiply(1, 0, 1).normalize();
        if (axis.lengthSqr() < .5) return lead;
        double angle = Math.floorMod(leg + slot, 8) * Math.PI / 4;
        var side = new Vec3(-axis.z, 0, axis.x);
        return new Lead(lead.point.add(axis.scale(12 * Math.cos(angle))).add(side.scale(12 * Math.sin(angle))),
                "PERIMETER");
    }

    // The old midfield circuit never reaches the far side of the opposing deployment. Probe
    // the last known sector, both rear flanks and midfield, even if the same runner keeps moving.
    Lead sweep(Encounter e, Encounter rival, Encounter.Member m, long now) {
        if (!cold(e, now)) return null;
        var lead = lead(e, rival, now);
        if (lead == null || rival == null) return null;
        int leg = m.searchLeg;
        var axis = rival.anchor.subtract(e.anchor).multiply(1, 0, 1).normalize();
        var side = new Vec3(-axis.z, 0, axis.x);
        int sign = (m.slot & 1) == 0 ? 1 : -1;
        return switch (Math.floorMod(leg, 6)) {
            case 0 -> lead;
            case 1, 4 -> new Lead(rival.anchor.add(axis.scale(10)).add(side.scale(
                    (leg % 6 == 1 ? sign : -sign) * 14)), "REAR_FLANK");
            case 2, 3 -> new Lead(GunnerBrain.sweepPoint(e.anchor, lead.point, m.slot, leg), "SECTOR_SWEEP");
            default -> null; // Periodically cross the original lanes, too.
        };
    }
}
