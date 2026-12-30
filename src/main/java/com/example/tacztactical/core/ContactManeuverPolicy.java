package com.example.tacztactical.core;

/**
 * Movement stays with tactical positioning until a threat is at pistol-advantage distance.
 * Outside that immediate envelope, observation and weapons advice belong to the squad plan,
 * not to a local "stop and shoot" override. Real LOS/ammo/weapon length still gate pulling the trigger.
 */
public final class ContactManeuverPolicy {
    /** Eight blocks: inside handgun/shotgun urgency; outside it keep manoeuvring or use cover. */
    public static final double PISTOL_ADVANTAGE_BLOCKS = 8.0;

    private ContactManeuverPolicy() {}

    public static boolean mayStopMovementToFire(double distanceBlocks) {
        return Double.isFinite(distanceBlocks) && distanceBlocks >= 0
                && distanceBlocks <= PISTOL_ADVANTAGE_BLOCKS;
    }
}
