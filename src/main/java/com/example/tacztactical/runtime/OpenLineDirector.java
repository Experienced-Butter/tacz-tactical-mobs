package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.team.OpenLinePolicy;
import com.example.tacztactical.core.team.OpenLinePolicy.Line;
import com.example.tacztactical.core.team.OpenLinePolicy.Soldier;
import com.example.tacztactical.core.team.OpenLinePolicy.XZ;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-thread formation window between orders. No targeting, fire, reload or pose authority. */
final class OpenLineDirector {
    private Line frame;
    private UUID authority;
    private final Map<UUID, BlockPos> goals = new HashMap<>();
    private final Map<UUID, Path> issued = new HashMap<>();
    private final Set<UUID> settled = new HashSet<>();
    private long enabledAt = -1, until = -1, retryAt, surveyAt;

    private static XZ xz(Vec3 p) { return new XZ(p.x, p.z); }

    private static boolean commanded(Encounter e, long now) {
        if (e.captain == null || e.target == null || e.withdrawing() || e.reactingToFirstContact(now)
                || e.paused() || e.waiting() || now < e.threatUntil) return false;
        if (e.arena) return e.squadCommand != null && e.squadCommand.activeFor(e.captain, now)
                && e.squadCommand.squadId().equals(e.id);
        if (e.command == null || !e.command.canStart(now, true, true)) return false;
        var order = e.command.type();
        return order == OrderType.HOLD || order == OrderType.SUPPRESS;
    }

    // BattleEnvironment is a deployment snapshot (ordinary encounters default to OPEN). Use
    // current, loaded, sky-exposed terrain for both; don't treat a removed wall as live cover.
    private static boolean flat(ServerLevel level, BlockPos base, int radius) {
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) {
            var pos = base.offset(dx, 0, dz);
            var sample = TerrainSurvey.classify(level, pos.getX(), pos.getZ());
            if (sample.kind() != TerrainMap.Kind.GROUND || sample.height() != pos.getY()
                    || sample.hard() || !level.canSeeSky(pos)) return false;
        }
        return true;
    }

    private static boolean clear(ServerLevel level, Pillager p, BlockPos from, Vec3 report) {
        var a = Vec3.atBottomCenterOf(from).add(0, 1.2, 0);
        var b = report.add(0, 1.2, 0);
        var to = BlockPos.containing(b);
        if (a.distanceToSqr(b) > 96 * 96 || !level.hasChunksAt(
                new BlockPos(Math.min(from.getX(), to.getX()), from.getY(), Math.min(from.getZ(), to.getZ())),
                new BlockPos(Math.max(from.getX(), to.getX()), to.getY(), Math.max(from.getZ(), to.getZ())))) return false;
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
                .getType() == HitResult.Type.MISS;
    }

    private static boolean free(Encounter.Member m, Pillager p, long now) {
        return m.peek == null && m.reloadStarted < 0 && !m.needsDraw && !p.isNoAi() && p.isAlive()
                && TeamPhaseDirector.fit(p) && !TeamPhaseDirector.pinned(m, now)
                && now >= m.hurtUntil && now >= m.relocateUntil && now >= m.coverAfter;
    }

    private static boolean armed(Pillager p) {
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        return gun != null && gun.loadedRounds() > 0;
    }

    private void survey(ServerLevel level, Encounter e, Pillager captain, long now) {
        surveyAt = now + 8;
        var roster = new ArrayList<Soldier>();
        for (var m : e.members.values()) {
            if (m.role == com.example.tacztactical.core.Role.SNIPER) continue;
            var p = SquadManager.loaded(level, e, m.id);
            if (p != null && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p)))
                roster.add(new Soldier(m.id, m.slot, xz(p.position()), p.isAlive() && !p.isNoAi() && TeamPhaseDirector.fit(p)));
        }
        var next = OpenLinePolicy.layout(frame, roster, xz(e.lastSeen));
        if (next == null) { goals.clear(); return; }
        int y = captain.getBlockY();
        goals.clear();
        // Slide the whole line along its lateral axis when an outer slot meets an obstacle.
        // Try one-block offsets symmetrically: 0, +1, -1, +2, -2 ... +16, -16.
        Line placed = next;
        double placement = 0;
        var field = CoverFront.field(level, e);
        var report = e.lastSeen.add(0, 1.62, 0);
        for (int step = 0; step <= 32; step++) {
            double shift = step == 0 ? 0 : ((step + 1) / 2) * (step % 2 == 1 ? 1 : -1);
            var candidate = OpenLinePolicy.shifted(next, shift);
            var center = BlockPos.containing(candidate.center().x(), y, candidate.center().z());
            if (!flat(level, center, 3) || !clear(level, captain, center, e.lastSeen)) continue;
            var trial = new HashMap<UUID, BlockPos>();
            for (var entry : candidate.stations().entrySet()) {
                var goal = OpenLinePolicy.goal(entry.getValue(), candidate.front(), cell -> {
                    var pos = BlockPos.containing(cell.x(), y, cell.z());
                    return flat(level, pos, 1) && clear(level, captain, pos, e.lastSeen);
                });
                if (goal != null) {
                    var target = BlockPos.containing(goal.x(), y, goal.z());
                    var member = SquadManager.loaded(level, e, entry.getKey());
                    if (member != null && member.position().distanceToSqr(Vec3.atBottomCenterOf(target)) <= 16 * 16
                            && CoverFront.station(field, member.position(), Vec3.atBottomCenterOf(target), report))
                        trial.put(entry.getKey(), target);
                }
            }
            if (trial.size() > goals.size()) {
                goals.clear();
                goals.putAll(trial);
                placed = candidate;
                placement = shift;
            }
            if (goals.size() == candidate.stations().size()) break;
        }
        if (goals.size() < 2) { goals.clear(); return; }
        if (frame != next) {
            frame = next;
            settled.clear();
            if (TacticalTrace.enabled()) for (var entry : frame.stations().entrySet()) {
                var s = placed.stations().get(entry.getKey());
                TacticalTrace.log(level, e, e.members.get(entry.getKey()), "OPEN_LINE_ASSIGN", "squad", e.id,
                        "targetDir", placed.front(), "center", placed.center(), "shift", placement,
                        "slot", s.index(), "offset", s.offset(), "goal", goals.get(entry.getKey()),
                        "spacing", OpenLinePolicy.SPACING, "assigned", goals.size() + "/" + frame.stations().size());
            }
        }
    }

    /** The phase owner calls this only between leases. There is no waiting for a missing slot.
     * A fixed timeout plus a combat-only interval bound the cost of a blocked/stalled deployment. */
    boolean deploy(ServerLevel level, Encounter e, long now) {
        if (now < retryAt || !commanded(e, now) || e.lastSeen == null || !e.members.containsKey(e.captain)
                || e.seenAt < 0 || now < e.seenAt || now - e.seenAt > 12) return false;
        var captain = SquadManager.loaded(level, e, e.captain);
        if (captain == null || !captain.isAlive() || !TeamPhaseDirector.fit(captain)
                || e.members.get(e.captain).role != Role.CAPTAIN || captain.isNoAi()) return false;
        var identity = e.arena ? e.squadCommand.id() : e.captain;
        if (!identity.equals(authority)) {
            authority = identity;
            frame = null;
            surveyAt = 0;
        }
        if (now >= surveyAt) survey(level, e, captain, now);
        if (!OpenLinePolicy.authorized(commanded(e, now), goals.size() >= 2, xz(e.lastSeen), e.seenAt, now)) return false;
        if (until < 0) until = now + 64;
        if (now >= until) { retryAt = now + 100; until = -1; return false; }
        boolean moving = false, executable = false;
        for (var entry : goals.entrySet()) {
            UUID id = entry.getKey();
            var p = SquadManager.loaded(level, e, id);
            var m = e.members.get(id);
            if (p == null || m == null || !p.isAlive() || p.isNoAi() || !armed(p)
                    || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))) continue;
            // A transient hurt/relocate cooldown must not discard the whole bounded window.
            // Ineligible members simply wait; walk() still enforces free(m,p,now) every tick.
            if (!free(m, p, now)) {
                if (!settled.contains(id)) executable = true;
                continue;
            }
            double distance = p.position().distanceTo(Vec3.atBottomCenterOf(entry.getValue()));
            if (OpenLinePolicy.settled(settled.contains(id), distance)) settled.add(id);
            else {
                settled.remove(id);
                executable = true;
                if (distance <= 16) moving = true;
            }
        }
        if (!moving && !executable) { until = -1; retryAt = now + 16; return false; }
        enabledAt = now;
        return true;
    }

    /** Cancel only paths actually issued here. Never stop a replacement escape or reload path. */
    void expire(ServerLevel level, Encounter e, long now) {
        if (enabledAt == now) return;
        for (var id : issued.keySet()) {
            var p = SquadManager.loaded(level, e, id);
            if (p != null && p.getNavigation().getPath() == issued.get(id)) p.getNavigation().stop();
        }
        issued.clear();
        if (until >= 0) { until = -1; retryAt = now + 24; }
        if (e.captain == null || e.target == null || e.withdrawing()) {
            frame = null;
            goals.clear();
            surveyAt = 0;
        }
    }

    boolean walk(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (enabledAt != now) return false;
        var goal = goals.get(m.id);
        var captain = e.captain == null ? null : SquadManager.loaded(level, e, e.captain);
        var nav = p.getNavigation();
        var old = issued.remove(m.id);
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        if (goal == null || !free(m, p, now) || !commanded(e, now) || captain == null || !captain.isAlive()
                || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p)) || gun == null || gun.loadedRounds() <= 0
                || e.lastSeen == null || p.getBlockY() != goal.getY()
                || p.position().distanceToSqr(Vec3.atBottomCenterOf(goal)) > 16 * 16
                || !CoverFront.station(CoverFront.field(level, e), p.position(), Vec3.atBottomCenterOf(goal),
                        e.lastSeen.add(0, 1.62, 0))) {
            if (old != null && old == nav.getPath()) nav.stop();
            return false;
        }
        var point = e.lastSeen.add(0, 1.2, 0);
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
        if (settled.contains(m.id)) {
            if (old != null && old == nav.getPath()) GunnerBrain.stop(m, p);
            return !e.arena; // Preserve a natural HOLD; the arena owner still runs self-defence.
        }
        var limits = LongGunStandoff.support(m.role, Perception.classify(gun.gunId().toString()))
                ? LongGunStandoff.capture(level, e, m, p.position(), e.lastSeen, FireControl.range(m.role, e.environment))
                : LongGunStandoff.FREE;
        if (!limits.permits(Vec3.atBottomCenterOf(goal))) {
            if (old != null && old == nav.getPath()) nav.stop();
            return blocked(m.id);
        }
        if (old != null && old == nav.getPath() && !old.isDone() && goal.equals(old.getTarget()) && limits.permitsPath(old)
                && flat(level, old.getNextNodePos(), 1)) {
            issued.put(m.id, old);
            return true;
        }
        if (old != null && old == nav.getPath()) nav.stop();
        if (!flat(level, p.blockPosition(), 1) || !clear(level, p, p.blockPosition(), e.lastSeen)) return blocked(m.id);
        var path = nav.createPath(goal, 0);
        if (path == null || !path.canReach() || path.isDone() || path.getNodeCount() > 24
                || !goal.equals(path.getNodePos(path.getNodeCount() - 1)) || !limits.permitsPath(path)) return blocked(m.id);
        for (int i = 0; i < path.getNodeCount(); i++) {
            var node = path.getNodePos(i);
            if (node.getY() != goal.getY() || !flat(level, node, 1)) return blocked(m.id);
        }
        GunnerBrain.stop(m, p);
        if (!nav.moveTo(path, MovementState.WALK.speedMultiplier()) || nav.getPath() == null) return blocked(m.id);
        if (!limits.permitsPath(nav.getPath())) {
            nav.stop();
            return blocked(m.id);
        }
        issued.put(m.id, nav.getPath());
        GunnerBrain.movement(m, p, MovementState.WALK);
        return true;
    }

    private boolean blocked(UUID id) {
        goals.remove(id); // Reconsider only on another survey, not every tick.
        return false;
    }
}
