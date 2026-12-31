package com.example.tacztactical.runtime;

import com.example.tacztactical.integration.tacz.TaczGunAdapter.State;

import java.util.Objects;
import java.util.StringJoiner;
import java.util.UUID;

/** Diagnostic values only. No entities, coordinates, saved state or tactical grants. */
final class P0Diagnostics {
    private P0Diagnostics() {}

    enum Lane { NOT_SAMPLED, PASS, NO_TARGET, NOLOS, OUTOFRANGE, UNLOADED, ALLY, BLOCK, STALE, WARNING }
    record Report(String source, long age) {}

    static long age(long now, long since) {
        return since < 0 || since > now ? -1 : now - since;
    }

    /** One stamp per director. Numeric cooldowns, ages and coordinates are not change keys. */
    record Stamp(long tick, UUID focus, UUID captain, String reason, String evidence) {
        boolean due(long now, UUID target, UUID issuer, String why, String bits, boolean gate) {
            if (now < tick || now - tick >= 20) return true;
            if (gate && now - tick < 5) return false; // Bound oscillating preconditions independently of attempts.
            return !Objects.equals(focus, target) || !Objects.equals(captain, issuer)
                    || !reason.equals(why) || !evidence.equals(bits);
        }
    }

    record Pose(boolean requested, boolean prone, boolean still, boolean canShoot, long age, int delay) {
        Boolean settled(State g) {
            if (g == null || delay < 0) return null;
            return requested && g.aiming() && !prone && !g.prone() && still && age >= delay;
        }
    }

    record Readiness(State gun, boolean emptyHand, boolean validAmmo, boolean warning, boolean needsDraw,
                     boolean sprint, boolean fit, long nextShot, long relocate, Pose pose, Lane direct, Lane area) {
        // Composite evidence, NOT the eligibility predicate. E.g. NEED_AIM is an execution hint only.
        String reasons() {
            var flags = new StringJoiner("|").setEmptyValue("NONE");
            if (gun == null) flags.add(emptyHand ? "NO_GUN" : "NO_GUN_SAMPLE");
            else {
                if (!validAmmo) flags.add("INVALID_AMMO");
                else if (gun.loadedRounds() == 0) flags.add("EMPTY");
                else if (gun.loadedRounds() < 6) flags.add("LOW_SUPPRESS_AMMO");
                if (gun.reloading()) flags.add("RELOAD");
                if (gun.bolting() || gun.needsBolt()) flags.add("BOLT");
                if (gun.shootCooldownMs() > 0) flags.add("COOLDOWN");
                if (!gun.canFire()) flags.add("CANNOT_FIRE");
                if (!pose.requested() || !gun.aiming()) flags.add("NEED_AIM");
                if (pose.prone() || gun.prone() || !pose.still() || !pose.canShoot()) flags.add("NEED_POSE");
                if (pose.delay() < 0) flags.add("UNKNOWN_DELAY");
                else if (pose.age() < pose.delay()) flags.add("UNSETTLED");
            }
            if (needsDraw || gun != null && gun.drawCooldownMs() > 0) flags.add("DRAW");
            if (warning) flags.add("WARNING");
            if (!fit) flags.add("HEALTH");
            if (sprint) flags.add("SPRINT");
            if (nextShot > 0) flags.add("NEXT_SHOT");
            if (relocate > 0) flags.add("RELOCATE");
            if (direct != Lane.PASS) flags.add("DIRECT_" + direct);
            if (area != Lane.PASS) flags.add("AREA_" + area);
            return flags.toString();
        }
    }
}
