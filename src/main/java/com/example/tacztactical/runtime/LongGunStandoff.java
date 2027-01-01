package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A veto on voluntary movement only. Never supplies a target, a route or a fire receipt. */
record LongGunStandoff(Vec3 origin, Vec3 front, double lead, double radius, Vec3 focus, List<Point> reports) {
    static final LongGunStandoff FREE = new LongGunStandoff(Vec3.ZERO, Vec3.ZERO, 0, 0, Vec3.ZERO, List.of());

    static boolean support(Role role, WeaponCategory weapon) {
        return LeaderlessAdvance.longGun(role) || weapon != null && weapon != WeaponCategory.CLOSE;
    }

    // Friendly roster only. Never resolve a rival from an id or infer one from a damage sector.
    static LongGunStandoff capture(ServerLevel level, Encounter e, Encounter.Member m, Vec3 feet, Vec3 focus, int range) {
        return capture(level, e, m, feet, focus, range, false);
    }

    static LongGunStandoff capture(ServerLevel level, Encounter e, Encounter.Member m, Vec3 feet, Vec3 focus, int range,
                                     boolean relief) {
        var screens = new ArrayList<Vec3>();
        Vec3 captain = relief && m.id.equals(e.captain) ? feet : null;
        for (var ally : e.members.values()) {
            if (ally == m || ally.missingSince >= 0) continue;
            boolean command = ally.id.equals(e.captain);
            if (!command && ally.role != Role.ASSAULTER && ally.role != Role.SHOTGUNNER) continue;
            var p = SquadManager.loaded(level, e, ally.id);
            if (p == null || !p.isAlive() || p.isNoAi()) continue;
            // Only the inherited bound uses the physical line of the disabled assault group.
            // Never stretch a fit group's normal line by including a wounded outlier.
            if ((command || !relief) && (ally.wounded.active() || !TeamPhaseDirector.fit(p))) continue;
            if (command) captain = p.position();
            else screens.add(p.position());
        }
        return relief ? reliefLimits(feet, focus, range, captain, screens, e.cover.threats)
                : limits(feet, focus, range, captain, screens, e.cover.threats);
    }

    static LongGunStandoff reliefLimits(Vec3 feet, Vec3 focus, int range, Vec3 captain, List<Vec3> screens, List<Point> reports) {
        if (captain == null || screens.isEmpty() || reports.isEmpty()) return null;
        var line = limits(feet, focus, range, captain, screens, reports);
        return line.lead() > 0 && line.front().lengthSqr() > 0 ? line : null;
    }

    static LongGunStandoff limits(Vec3 feet, Vec3 focus, int range, Vec3 captain, List<Vec3> screens, List<Point> reports) {
        var base = captain == null ? feet : captain;
        var axis = new Vec3(focus.x - base.x, 0, focus.z - base.z).normalize();
        double radius = Math.min(30, .75 * range);
        double lead = Double.POSITIVE_INFINITY;
        if (!screens.isEmpty()) {
            // The foremost actual position defines the screen, not a rear straggler or its destination.
            lead = Double.NEGATIVE_INFINITY;
            for (var screen : screens) lead = Math.max(lead, screen.subtract(feet).dot(axis) - 2);
        } else if (captain != null) {
            // With only distant reports, don't strand the last base guns outside their range.
            for (var report : reports) {
                if (distance2(feet, report.x(), report.z()) <= square(radius + 6)) {
                    lead = captain.subtract(feet).dot(axis) + 6;
                    break;
                }
            }
        }
        return new LongGunStandoff(feet, axis, Math.max(0, lead), radius, focus, reports);
    }

    boolean permits(Vec3 goal) { return segment(origin, goal); }

    /** Check the actual remaining vanilla path, including detours and previously issued paths. */
    boolean permitsPath(Path path) {
        if (this == FREE || path == null) return true;
        var from = origin;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var node = path.getNodePos(i);
            if (i == path.getNextNodeIndex() && node.equals(BlockPos.containing(origin))) continue;
            var to = Vec3.atBottomCenterOf(node);
            if (!segment(from, to)) return false;
            from = to;
        }
        return true;
    }

    private boolean segment(Vec3 from, Vec3 to) {
        if (this == FREE) return true;
        if (to == null || !(to.subtract(origin).dot(front) <= lead + 1e-6)) return false;
        if (!outside(from, to, focus.x, focus.z)) return false;
        for (var report : reports) if (!outside(from, to, report.x(), report.z())) return false;
        return true;
    }

    // If contact walked into the buffer, still allow a lateral escape or withdrawal, never a closer pass.
    private boolean outside(Vec3 from, Vec3 to, double x, double z) {
        double dx = to.x - from.x, dz = to.z - from.z;
        double len2 = square(dx) + square(dz);
        if (len2 == 0) return true;
        double t = Math.clamp(((x - from.x) * dx + (z - from.z) * dz) / len2, 0, 1);
        return square(from.x + t * dx - x) + square(from.z + t * dz - z) + 1e-6
                >= Math.min(square(radius), distance2(from, x, z));
    }

    private static double distance2(Vec3 pos, double x, double z) { return square(pos.x - x) + square(pos.z - z); }
    private static double square(double value) { return value * value; }
}
