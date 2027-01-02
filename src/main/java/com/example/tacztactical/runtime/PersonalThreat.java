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
    record Sight(LivingEntity target, Vec3 point, long tick, double visibility, double speed, boolean peripheral) {}
    private final Map<UUID, ThreatPriority.Sample> history = new HashMap<>();
    private int cursor;
    private UUID held;
    private boolean closeWatch;
    private Vec3 lastCenter;
    private long since, lastTick = -1;
    private long watchPlan = -1;
    private long checkingSide = -1;
    final RearAmbush rear = new RearAmbush();

    /** Only called after this tick's own in-cone LOS and safe body lane. */
    Sight closeSight(LivingEntity enemy, Vec3 point, double visibility, long now) {
        double speed = trackClose(enemy.getUUID(), enemy.getBoundingBox().getCenter(), now);
        return new Sight(enemy, point, now, visibility, speed, false);
    }

    double trackClose(UUID id, Vec3 center, long now) {
        boolean continuous = watchPlan == -1 && id.equals(held) && lastTick == now - 1;
        if (!continuous) {
            aimSince = -1;
            since = now;
        }
        watchPlan = -1;
        held = id;
        lastTick = now;
        double speed = continuous ? center.distanceTo(lastCenter) : 0;
        lastCenter = center;
        return speed;
    }

    boolean checkingSide(long now) { return checkingSide == now; }
    long aimSince = -1;
    private long nextGateTrace, nextScanTrace;

    // Diagnostics only: never feed a trace timestamp back into acquisition or aim ownership.
    void watchBlocked(ServerLevel level, Encounter e, Encounter.Member m, long plan, long now, String reason) {
        if (now < nextGateTrace) return;
        nextGateTrace = now + 16;
        TacticalTrace.log(level, e, m, "TEAM_WATCH_BLOCKED", "plan", plan, "reason", reason,
                "hurtRemaining", Math.max(0L, m.hurtUntil - now));
    }

    // A cooling rifle may keep looking at a continuously verified contact, not acquire a new aim
    // from scratch. The trigger still requires canFire, native cooldown and the scheduled nextShot.
    boolean tracking(long plan, long now) {
        return watchPlan == plan && held != null && lastTick == now - 1;
    }

    boolean watchDue(long plan, long now, int slot) {
        return tracking(plan, now) || Math.floorMod(now + slot, 4) == 0;
    }

    void raised(long now) {
        if (aimSince < 0 && lastTick == now) aimSince = now;
    }

    boolean owns(UUID target, long now) {
        return lastTick == now && held != null && held.equals(target)
                && aimSince >= since && aimSince <= now;
    }

    boolean owns(Sight sight, long now) {
        return owns(sight.target().getUUID(), now);
    }

    static ThreatPriority.Sample original(ServerLevel level, Encounter e, Pillager p, long now, int range) {
        LivingEntity target = CombatTarget.resolve(level, e);
        if (Perception.visible(level, e, p, target, range)
                && Perception.inView(p.getViewVector(1F), target.getEyePosition().subtract(p.getEyePosition()))) {
            return new ThreatPriority.Sample(p.distanceTo(target), now);
        }
        var report = e.cover.observed(e.target, now, ThreatPriority.MEMORY);
        return report == null ? null : new ThreatPriority.Sample(
                p.getEyePosition().distanceTo(new Vec3(report.x(), report.y(), report.z())), e.cover.visualTick(e.target));
    }

    // Only redistribute a new, non-urgent personal contact. Rerun the original
    // selector: a peer's soft claim cannot validate a sample or grant watch range.
    static UUID distribute(Encounter e, Encounter.Member m, UUID original, long now, int range,
                           ThreatPriority.Sample focus, boolean watch, java.util.List<ThreatPriority.Contact> contacts) {
        var board = e.phase.machineGuns;
        if (original == null || original.equals(e.target) || !MachineGunCoordinator.paired(e, m)
                || !MachineGunCoordinator.free(e, m) || !board.claimed(e, m, original, now)) return original;
        var spare = new ArrayList<ThreatPriority.Contact>();
        boolean duplicate = false;
        for (var contact : contacts) {
            var sight = contact.sight();
            if (!contact.clear() || sight == null || !sight.fresh(now) || sight.tick() != now || sight.peripheral()
                    || sight.distance() > range || contact.id() == null || contact.id().equals(e.target)) continue;
            if (contact.id().equals(original)) duplicate = sight.distance() > 12;
            else if (!board.claimed(e, m, contact.id(), now)) spare.add(contact);
        }
        if (!duplicate || spare.isEmpty()) return original;
        UUID alternate = watch ? OverwatchOpportunity.choose(now, range, null, spare)
                : ThreatPriority.chooseLocal(m.role, now, range, focus, null, -1, spare);
        return alternate == null ? original : alternate;
    }

    Sight select(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, long watch,
                 boolean fullRange, boolean acquire, boolean nearOnly) {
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
        int checked = 0, visible = 0, inView = 0, peripheral = 0, detectable = 0, confirmed = 0;
        // One scan only. Never feed diagnostic counts into history, targeting or fire control.
        var rejects = watch >= 0 && scan ? new OverwatchOpportunity.PeripheralRejects() : null;
        if (scan) history.values().removeIf(s -> !s.fresh(now));
        // Four rotating roster slots per scan, plus the existing aim every tick, even between scans.
        for (int i = 0; i < roster.size(); i++) {
            var enemy = roster.get((cursor + i) % roster.size());
            UUID id = enemy.getUUID();
            if (id.equals(e.target) || !id.equals(held) && (!scan || i >= 4)) continue;
            checked++;
            if (!Perception.visible(level, e, p, enemy, fullRange ? range : Math.min(range, ThreatPriority.EXIT))) continue;
            visible++;
            Vec3 look = p.getViewVector(1F);
            Vec3 delta = enemy.getEyePosition().subtract(p.getEyePosition());
            boolean side = !Perception.inView(look, delta);
            if (side) {
                if (!NearDefence.turn(watch, m.role, now >= m.hurtUntil && !m.prone,
                        look, delta, p.distanceToSqr(enemy))) {
                    if (!OverwatchOpportunity.peripheral(watch, look, delta, p.distanceToSqr(enemy), rejects)) continue;
                }
                peripheral++;
            } else inView++;
            double visibility = Perception.visibility(level, enemy);
            if (!(p.distanceToSqr(enemy) <= envelope * envelope * visibility)) continue;
            detectable++;
            Vec3 point = FireControl.visiblePoint(level, e, p, enemy.getBoundingBox(), range, null);
            if (point == null) continue;
            double speed = id.equals(held) ? lastCenter.distanceTo(enemy.getBoundingBox().getCenter()) : 0;
            var sample = new ThreatPriority.Sample(p.distanceTo(enemy), now, side);
            var earlier = history.get(id);
            if (scan) history.put(id, sample);
            var contact = new ThreatPriority.Contact(id, sample, earlier, true);
            if (watch < 0 && side && scan && !contact.confirmed(now)) checkingSide = now;
            if ((nearOnly || watch < 0 && (side || earlier != null && earlier.peripheral() && !id.equals(held)))
                    && !NearDefence.verified(contact, held, now, range)) continue;
            contacts.add(contact);
            if (contact.confirmed(now)) confirmed++;
            samples.add(new Sight(enemy, point, now, visibility, speed, side));
        }
        if (scan && !roster.isEmpty()) cursor = (cursor + 4) % roster.size();
        UUID next = null;
        ThreatPriority.Sample focus = null;
        if (!contacts.isEmpty()) {
            focus = original(level, e, p, now, range);
            if (watch < 0) next = ThreatPriority.chooseLocal(m.role, now, range, focus, held, since, contacts);
            else {
                next = OverwatchOpportunity.close(now, range, focus, closeWatch ? held : null, since, contacts);
                closeWatch = next != null;
                if (next == null && fullRange) next = OverwatchOpportunity.choose(now, range, held, contacts);
            }
        }
        boolean paired = MachineGunCoordinator.paired(e, m) && MachineGunCoordinator.free(e, m);
        if (paired && scan && held == null) {
            var board = e.phase.machineGuns;
            UUID original = next;
            boolean protectedPick = nearOnly || watch >= 0 && (closeWatch || !fullRange);
            if (!protectedPick && next != null && contacts.size() > 1)
                next = distribute(e, m, next, now, range, focus, watch >= 0, contacts);
            if (next != null && !next.equals(original)) {
                if (board.allowTrace(m.id, now, "MG_TARGET", next)) TacticalTrace.log(level, e, m, "MG_TARGET",
                        "original", TacticalTrace.code(original), "alternate", TacticalTrace.code(next),
                        "focus", TacticalTrace.code(e.target), "watch", watch);
            } else {
                board.trace(level, e, m, now, "MG_TARGET_CHECK", "reason", contacts.isEmpty() ? "no_contact"
                        : next == null ? "priority" : protectedPick ? "protected" : contacts.size() < 2 ? "single"
                        : !board.claimed(e, m, next, now) ? "unclaimed" : "no_safe_alternate");
            }
        }
        if (next == null) {
            if (paired) e.phase.machineGuns.selected(m.id, null, now);
            if (watch >= 0 && scan && now >= nextScanTrace) {
                nextScanTrace = now + 16;
                TacticalTrace.log(level, e, m, "TEAM_WATCH_NO_PICK", "plan", watch, "fullRange", fullRange,
                        "range", range, "checked", checked, "visible", visible, "inView", inView,
                        "detectable", detectable, "clear", contacts.size(), "confirmed", confirmed, "peripheral", peripheral,
                        "sideFar", rejects.tooFar, "sideBack", rejects.behind,
                        "sideVert", rejects.vertical, "sideDeg", rejects.degenerate);
            }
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
                        "watchPlan", watch, "closeWatch", watch >= 0 && closeWatch, "peripheral", sight.peripheral(),
                        "nearOnly", nearOnly);
                since = now;
                aimSince = -1;
            }
            held = next;
            if (paired) e.phase.machineGuns.selected(m.id, sight.peripheral() ? null : next, now);
            lastTick = now;
            lastCenter = sight.target.getBoundingBox().getCenter();
            return sight;
        }
        return null;
    }
}
