package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A single survey's view of friendly marksmen. Never holds entities or enemy observations. */
record SniperCoordinator(List<Peer> peers) {
    record Peer(Vec3 feet, Vec3 destination, long departed, boolean reloading, Vec3 direction) {
        Peer(Vec3 feet, Vec3 destination, long departed, boolean reloading) {
            this(feet, destination, departed, reloading, null);
        }

        Peer guarding(Vec3 direction) {
            return new Peer(feet, destination, departed, reloading, direction);
        }

        static Peer observed(Vec3 feet, Vec3 goal, long departed, boolean reloading, boolean wounded) {
            // An incapacitated ally is still a physical obstacle, not a moving partner.
            return new Peer(feet, wounded || reloading ? null : goal, departed, reloading && !wounded);
        }
    }

    // Cover a moving/reloading partner from an existing useful lane. If blind, give a
    // departing partner only a short head start; neither a deadlock nor a safety veto.
    boolean holdPosition(boolean usefulLane, boolean pressure, long now) {
        if (pressure) return false;
        for (var peer : peers) {
            if (usefulLane && (peer.destination != null || peer.reloading)) return true;
            if (peer.destination != null && now >= peer.departed && now - peer.departed < 8) return true;
        }
        return false;
    }

    boolean conflicts(Vec3 feet, Vec3 target, double eyeHeight) {
        for (var peer : peers) {
            if (conflict(feet, peer.feet, target, eyeHeight)
                    || peer.destination != null && conflict(feet, peer.destination, target, eyeHeight)) return true;
            if (peer.direction != null) {
                var origin = peer.feet.add(0, eyeHeight, 0);
                if (body(feet).clip(origin, origin.add(peer.direction)).isPresent()) return true;
            }
        }
        return false;
    }

    private static boolean conflict(Vec3 a, Vec3 b, Vec3 target, double eyeHeight) {
        // At the same elevation, squares within two steps can share the same one-step hide.
        double dx = Math.floor(a.x) - Math.floor(b.x), dz = Math.floor(a.z) - Math.floor(b.z);
        if (Math.abs(a.y - b.y) < 2 && dx * dx + dz * dz <= 4) return true;
        return body(a).clip(b.add(0, eyeHeight, 0), target).isPresent()
                || body(b).clip(a.add(0, eyeHeight, 0), target).isPresent();
    }

    private static AABB body(Vec3 at) {
        return new AABB(at.x - .45, at.y, at.z - .45, at.x + .45, at.y + 2, at.z + .45);
    }

    // Maximise the smallest 3-D angle at the report, not distance travelled. Six points
    // cannot by themselves outweigh a lost lane or the eight-point clear-lane hysteresis.
    double sector(Vec3 eye, Vec3 target, double eyeHeight) {
        if (peers.isEmpty()) return 0;
        var bearing = eye.subtract(target).normalize();
        double bonus = 6;
        for (var peer : peers) {
            var station = peer.destination == null ? peer.feet : peer.destination;
            var other = peer.direction == null ? station.add(0, eyeHeight, 0).subtract(target).normalize()
                    : peer.direction.normalize().scale(-1);
            bonus = Math.min(bonus, 30 * bearing.distanceTo(other));
        }
        return bonus;
    }

    /** Per shooter. An ADS attempt, failure or dry trigger never reserves the next shot. */
    static final class Volley {
        private UUID shotTarget;
        private long firedAt = -1, waitingSince = -1;
        private boolean spentLast;

        void resetWait() { waitingSince = -1; }

        void afterAttempt(UUID target, long now, boolean lastRound, int before, int after) {
            if (after <= before) return;
            shotTarget = target;
            firedAt = now;
            spentLast = lastRound;
            resetWait();
        }

        boolean defer(Encounter team, Encounter.Member self, long now, boolean lastRound,
                      Predicate<UUID> alive) {
            return defer(team, self, team.target, now, lastRound, alive);
        }

        boolean defer(Encounter team, Encounter.Member self, UUID victim, long now, boolean lastRound,
                      Predicate<UUID> alive) {
            if (victim == null) return false;
            // A larger roster cannot keep extending one marksman's wait indefinitely.
            if (waitingSince >= 0 && now - waitingSince >= 16) {
                resetWait();
                return false;
            }
            for (var peer : team.members.values()) {
                if (peer == self || peer.role != Role.SNIPER || peer.missingSince >= 0 || peer.wounded.active()) continue;
                var volley = peer.sniper.volley;
                if (!victim.equals(volley.shotTarget) || now < volley.firedAt) continue;
                // Offset two imminent empty magazines, never postpone FieldReload itself.
                int gap = lastRound && volley.spentLast ? 16 : 6;
                if (now - volley.firedAt < gap && alive.test(peer.id)) {
                    if (waitingSince < 0 || now < waitingSince) waitingSince = now;
                    return true;
                }
            }
            resetWait();
            return false;
        }
    }
}
