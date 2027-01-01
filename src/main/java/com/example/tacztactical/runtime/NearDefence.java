package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Narrow exceptions for a stranded spare or a free gun. Neither grants a firing duty. */
final class NearDefence {
    static final int NEAR = 12;
    private static final int REAR = 6;

    private NearDefence() {}

    static boolean stranded(long age, double reportedDistance, int range, boolean direct, boolean liveFloor) {
        return age >= 2 * NoPlanWindow.RETRY && range > NEAR && Double.isFinite(reportedDistance)
                && reportedDistance > range && !direct && !liveFloor;
    }

    /** Called only after visible(). Beyond point blank both horizontal and 3D hemispheres matter. */
    static boolean turn(long watch, Role role, boolean available, Vec3 look, Vec3 delta, double distanceSquared) {
        if (watch >= 0 || !available || !(LeaderlessAdvance.longGun(role) || role == Role.CAPTAIN)
                || !(distanceSquared > 0 && distanceSquared <= NEAR * NEAR)
                || !(look.horizontalDistanceSqr() > 1.e-6 && delta.horizontalDistanceSqr() > 1.e-6)
                || !Double.isFinite(look.lengthSqr()) || !Double.isFinite(delta.lengthSqr())) return false;
        return distanceSquared <= REAR * REAR || look.x * delta.x + look.z * delta.z >= 0 && look.dot(delta) >= 0;
    }

    /** A side observation is not a lock. Require two near observations before selecting it;
     * a continuously held target is still checked for current sight and a safe line every tick. */
    static boolean verified(ThreatPriority.Contact c, UUID held, long now, int range) {
        return c.eligible(now, Math.min(range, NEAR)) && (c.id().equals(held)
                || c.confirmed(now) && c.earlier().distance() <= Math.min(range, NEAR));
    }
}
