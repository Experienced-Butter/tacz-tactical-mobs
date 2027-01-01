package com.example.tacztactical.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

/** Private visual samples. The only live entity reference is in the current call's Sight. */
final class PersonalThreat {
    record Sight(LivingEntity target, Vec3 point, long tick, double visibility, double speed) {}
    private final Map<UUID, ThreatPriority.Sample> history = new HashMap<>();
    private int cursor;
    private UUID held;
    private boolean closeWatch;
    private Vec3 lastCenter;
    private long since, lastTick = -1;
    private long watchPlan = -1;
    long aimSince = -1;

    // A cooling rifle may keep looking at a continuously verified contact, not acquire a new aim
    // from scratch. The trigger still requires canFire, native cooldown and the scheduled nextShot.
    boolean tracking(long plan, long now) {
        return watchPlan == plan && held != null && lastTick == now - 1;
    }

    boolean watchDue(long plan, long now, int slot) {
        return tracking(plan, now) || Math.floorMod(now + slot, 4) == 0;
    }

    boolean owns(Sight sight, long now) {
        return lastTick == now && held != null && held.equals(sight.target().getUUID())
                && aimSince >= since && aimSince <= now;
    }

    private static ThreatPriority.Sample original(ServerLevel level, Encounter e, Pillager p, long now, int range) {
        LivingEntity target = CombatTarget.resolve(level, e);
        if (Perception.visible(level, e, p, target, range)
                && Perception.inView(p.getViewVector(1F), target.getEyePosition().subtract(p.getEyePosition()))) {
            return new ThreatPriority.Sample(p.distanceTo(target), now);
        }
        var report = e.cover.observed(e.target, now, ThreatPriority.MEMORY);
        return report == null ? null : new ThreatPriority.Sample(
                p.getEyePosition().distanceTo(new Vec3(report.x(), report.y(), report.z())), e.cover.visualTick(e.target));
    }

    Sight select(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, long watch,
                 boolean fullRange, boolean acquire) {
        if (watchPlan != watch) {
            watchPlan = watch;
            history.clear();
            held = null;
            aimSince = -1;
        }
        if (lastTick < 0 || now - lastTick != 1) held = null;
        boolean scan = acquire && Math.floorMod(now + m.slot, 4) == 0;
        if (!scan && held == null) return null;
        int range = FireControl.range(m.role, e.environment);
        double envelope = Perception.scanRange(true, m.role, false);
        var roster = CombatTarget.candidates(level, e);
        var contacts = new ArrayList<ThreatPriority.Contact>();
        var samples = new ArrayList<Sight>();
        if (scan) history.values().removeIf(s -> !s.fresh(now));
        // Four rotating roster slots per scan, plus the existing aim every tick, even between scans.
        for (int i = 0; i < roster.size(); i++) {
            var enemy = roster.get((cursor + i) % roster.size());
            UUID id = enemy.getUUID();
            if (id.equals(e.target) || !id.equals(held) && (!scan || i >= 4)) continue;
            if (!Perception.visible(level, e, p, enemy, fullRange ? range : Math.min(range, ThreatPriority.EXIT))
                    || !Perception.inView(p.getViewVector(1F), enemy.getEyePosition().subtract(p.getEyePosition()))) continue;
            double visibility = Perception.visibility(level, enemy);
            if (!(p.distanceToSqr(enemy) <= envelope * envelope * visibility)) continue;
            Vec3 point = FireControl.visiblePoint(level, e, p, enemy.getBoundingBox(), range, null);
            if (point == null) continue;
            double speed = id.equals(held) ? lastCenter.distanceTo(enemy.getBoundingBox().getCenter()) : 0;
            var sample = new ThreatPriority.Sample(p.distanceTo(enemy), now);
            var earlier = history.get(id);
            if (scan) history.put(id, sample);
            contacts.add(new ThreatPriority.Contact(id, sample, earlier, true));
            samples.add(new Sight(enemy, point, now, visibility, speed));
        }
        if (scan && !roster.isEmpty()) cursor = (cursor + 4) % roster.size();
        UUID next = null;
        if (!contacts.isEmpty()) {
            var focus = original(level, e, p, now, range);
            if (watch < 0) next = ThreatPriority.choose(now, range, focus, held, since, contacts);
            else {
                next = OverwatchOpportunity.close(now, range, focus, closeWatch ? held : null, since, contacts);
                closeWatch = next != null;
                if (next == null && fullRange) next = OverwatchOpportunity.choose(now, range, held, contacts);
            }
        }
        if (next == null) {
            if (held != null) TacticalTrace.log(level, e, m, "PERSONAL_RELEASE", "previous", TacticalTrace.code(held));
            held = null;
            aimSince = -1;
            return null;
        }
        for (Sight sight : samples) {
            if (!next.equals(sight.target.getUUID())) continue;
            if (!next.equals(held)) {
                TacticalTrace.log(level, e, m, "PERSONAL_RETARGET", "previous", TacticalTrace.code(held == null ? e.target : held),
                        "next", TacticalTrace.code(next), "targetDist", p.distanceTo(sight.target), "range", range,
                        "watchPlan", watch, "closeWatch", watch >= 0 && closeWatch);
                since = now;
                aimSince = -1;
            }
            held = next;
            lastTick = now;
            lastCenter = sight.target.getBoundingBox().getCenter();
            return sight;
        }
        return null;
    }
}
