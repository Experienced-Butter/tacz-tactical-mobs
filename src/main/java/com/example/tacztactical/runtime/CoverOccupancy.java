package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Foot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-thread arena reservations. Never persist these or treat them as sight reports. */
final class CoverOccupancy {
    static final int TTL = 20;
    static final String STATION = "support_station"; // One mobile support gun per squad.
    record Lease(UUID squad, UUID member, String cover, Foot feet, boolean exit, long until) {}
    private final Map<UUID, Lease> leases = new HashMap<>();

    static boolean near(Foot a, Foot b) {
        double dx = (double) a.x() - b.x(), dz = (double) a.z() - b.z();
        return Math.abs((long) a.y() - b.y()) <= 1 && dx * dx + dz * dz <= 4;
    }

    boolean free(UUID squad, UUID member, String cover, Foot feet, long now) {
        for (Lease other : leases.values()) {
            if (now >= other.until || other.member.equals(member) && other.squad.equals(squad)) continue;
            if (other.feet.equals(feet) || other.squad.equals(squad) && cover != null && cover.equals(other.cover)
                    || !other.squad.equals(squad) && near(other.feet, feet)) return false;
        }
        return true;
    }

    /** A null cover ID denotes a short CQB exit, not another face of a hide. */
    boolean claim(UUID squad, UUID member, String cover, Foot feet, long now) {
        if (!free(squad, member, cover, feet, now)) return false;
        leases.put(member, new Lease(squad, member, cover, feet, cover == null, now + TTL));
        return true;
    }

    boolean owns(UUID squad, UUID member, Foot feet, boolean exit, long now) {
        Lease l = leases.get(member);
        return l != null && l.until > now && l.squad.equals(squad) && l.feet.equals(feet) && l.exit == exit;
    }

    Lease release(UUID member, boolean exit) {
        Lease l = leases.get(member);
        return l != null && l.exit == exit ? leases.remove(member) : null;
    }

    void releaseStation(UUID squad, UUID member, Foot feet) {
        var old = leases.get(member);
        if (old != null && old.squad.equals(squad) && STATION.equals(old.cover) && old.feet.equals(feet))
            leases.remove(member);
    }

    Lease remove(UUID member) { return leases.remove(member); }
    void retire(UUID squad) { leases.values().removeIf(l -> l.squad.equals(squad)); }

    List<Lease> expire(long now) {
        var expired = new ArrayList<Lease>();
        leases.values().removeIf(l -> now >= l.until && expired.add(l));
        return expired;
    }
}
