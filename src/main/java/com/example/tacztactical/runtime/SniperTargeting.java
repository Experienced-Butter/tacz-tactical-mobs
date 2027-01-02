package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** One recommendation per member and tick. No entity, point or firing permission is cached. */
final class SniperTargeting {
    private long tick = -1;
    private UUID teamFocus, rival, assigned;

    record Lane(UUID target, double value) {}
    record Row(UUID shooter, List<Lane> lanes) {}

    static double value(Role role, double distance, double angle, boolean continuing) {
        int priority = role == Role.SNIPER || role == Role.MACHINE_GUNNER ? 12 : role == Role.CAPTAIN ? 9 : 0;
        return priority + Math.min(8, angle / 5) - distance / 10 + (continuing ? 18 : 0);
    }

    static double angle(Vec3 eye, Vec3 main, Vec3 point) {
        if (main == null) return 0;
        double cos = main.subtract(eye).normalize().dot(point.subtract(eye).normalize());
        return Math.toDegrees(Math.acos(Math.clamp(cos, -1, 1)));
    }

    // Prefer an unclaimed lane. Re-home another shooter only to gain a distinct target.
    private static boolean claim(Row row, Map<UUID, Row> owners, Set<UUID> visited) {
        for (var lane : row.lanes) {
            if (owners.putIfAbsent(lane.target, row) == null) return true;
        }
        for (var lane : row.lanes) {
            if (visited.add(lane.target) && claim(owners.get(lane.target), owners, visited)) {
                owners.put(lane.target, row);
                return true;
            }
        }
        return false;
    }

    static Map<UUID, UUID> allocate(UUID main, List<Row> rows) {
        if (main == null || rows.size() < 2) return Map.of();
        var order = Comparator.comparing((Lane l) -> !main.equals(l.target))
                .thenComparing(Comparator.comparingDouble(Lane::value).reversed()).thenComparing(Lane::target);
        var owners = new HashMap<UUID, Row>();
        for (var row : rows.stream().sorted(Comparator.comparing(Row::shooter)).toList()) {
            claim(new Row(row.shooter, row.lanes.stream().sorted(order).toList()), owners, new HashSet<>());
        }
        if (owners.size() < 2) return Map.of(); // old single-target volley, including surplus shooters
        var result = new HashMap<UUID, UUID>();
        owners.forEach((target, row) -> result.put(row.shooter, target));
        return result;
    }

    static boolean available(Encounter.Member m, boolean loaded, boolean moving, long now) {
        return m.role == Role.SNIPER && m.missingSince < 0 && !m.wounded.active() && !moving
                && loaded && !m.needsDraw && m.reloadStarted < 0 && !m.fieldReload.moving()
                && now >= m.hurtUntil && !TeamPhaseDirector.pinned(m, now);
    }

    static Vec3 detectablePoint(Vec3 look, Vec3 delta, double distanceSquared, double visibility, int range,
                                 Supplier<Vec3> checkedBody) {
        double envelope = Perception.scanRange(true, Role.SNIPER, false);
        return distanceSquared <= (double) range * range && distanceSquared <= envelope * envelope * visibility
                && Perception.inView(look, delta) ? checkedBody.get() : null;
    }

    private static PersonalThreat.Sight sample(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                                LivingEntity enemy, long now) {
        int range = FireControl.range(Role.SNIPER, e.environment);
        if (!Perception.visible(level, e, p, enemy, range)) return null;
        double visibility = Perception.visibility(level, enemy);
        Vec3 point = detectablePoint(p.getViewVector(1F), enemy.getEyePosition().subtract(p.getEyePosition()),
                p.distanceToSqr(enemy), visibility, range,
                () -> FireControl.visiblePoint(level, e, p, enemy.getBoundingBox(), range, null));
        if (point == null) return null;
        var sight = new PersonalThreat.Sight(enemy, point, now, visibility, 0, false);
        if (enemy.getUUID().equals(e.target)) return point.equals(enemy.getBoundingBox().getCenter()) ? sight : null;
        // A probe never changes ownership or starts ADS. Only the selected marksman tracks speed.
        return e.phase.mayDefend(level, e, m, p, now, sight) ? sight : null;
    }

    private static Row survey(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                              List<? extends LivingEntity> roster, long now) {
        var contacts = new ArrayList<PersonalThreat.Sight>();
        Vec3 main = null;
        for (var enemy : roster) {
            var seen = sample(level, e, m, p, enemy, now);
            if (seen == null) continue;
            contacts.add(seen);
            if (enemy.getUUID().equals(e.target)) main = seen.point();
        }
        var lanes = new ArrayList<Lane>();
        var rivalTeam = SquadManager.get(level).squads.get(e.rival);
        var previous = m.sniper.targeting;
        for (var seen : contacts) {
            UUID id = seen.target().getUUID();
            var member = rivalTeam == null ? null : rivalTeam.members.get(id);
            boolean held = previous.tick == now - 1 && id.equals(previous.assigned) && e.rival.equals(previous.rival);
            var eye = p.getEyePosition();
            lanes.add(new Lane(id, value(member == null ? null : member.role, eye.distanceTo(seen.point()),
                    angle(eye, main, seen.point()), held)));
        }
        return new Row(m.id, lanes);
    }

    private static void distribute(ServerLevel level, Encounter e, long now) {
        var team = e.members.values().stream().filter(m -> m.role == Role.SNIPER && m.missingSince < 0).toList();
        if (team.size() < 2) return;
        var roster = CombatTarget.candidates(level, e);
        var rows = new ArrayList<Row>();
        if (roster.size() >= 2) for (var m : team) {
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null || !p.isAlive() || p.isNoAi() || m.local == null || e.phase.occupied(m.id)) continue;
            var gun = TaczGunAdapter.snapshot(p).orElse(null);
            boolean loaded = TeamPhaseDirector.operable(m, gun) && gun.loadedRounds() > 0;
            if (available(m, loaded, m.sniper.moving() || p.isSprinting() || !p.getNavigation().isDone(), now))
                rows.add(survey(level, e, m, p, roster, now));
        }
        var plan = allocate(e.target, rows);
        for (var m : team) m.sniper.targeting.remember(e, now, plan.get(m.id));
    }

    void remember(Encounter e, long now, UUID choice) {
        tick = now;
        rival = e.rival;
        teamFocus = e.target;
        assigned = choice;
    }

    UUID recommendation(Encounter e, long now) {
        return tick == now && teamFocus != null && teamFocus.equals(e.target) && rival != null && rival.equals(e.rival)
                ? assigned : null;
    }

    PersonalThreat.Sight select(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean loaded) {
        if (!e.arena || e.playerMode() || e.target == null || e.rival == null || e.waiting() || e.paused()
                || e.withdrawing() || !e.phase.localRecovery() || now < e.threatUntil
                || !available(m, loaded, m.sniper.moving(), now)) return null;
        if (tick != now || !e.target.equals(teamFocus) || !e.rival.equals(rival)) distribute(level, e, now);
        var id = recommendation(e, now);
        if (id == null || id.equals(e.target) || !(level.getEntity(id) instanceof LivingEntity enemy)) return null;
        var verified = sample(level, e, m, p, enemy, now);
        return verified == null ? null : m.defence.closeSight(enemy, verified.point(), verified.visibility(), now);
    }
}
