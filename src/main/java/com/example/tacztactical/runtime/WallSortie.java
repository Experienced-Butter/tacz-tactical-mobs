package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;

import java.util.*;

import static com.example.tacztactical.runtime.CoverConflictDirector.foot;
import static com.example.tacztactical.runtime.CoverConflictDirector.step;

/** Per-encounter, movement-only handoff. No targets, reports, support receipts or firing orders are written. */
final class WallSortie {
    private static final int LEG = 12;
    private record Leg(UUID opponent, Foot exit, long until, Set<Foot> visited) {}
    private final Map<UUID, Leg> moving = new HashMap<>();
    private final Map<UUID, Long> retry = new HashMap<>();
    private Map<UUID, UUID> pairs = Map.of();

    static boolean independent(boolean commander, boolean withdrawing) {
        return !commander && !withdrawing;
    }

    static boolean personal(Role role, boolean linked, boolean withdrawing, boolean defensive, boolean unsupported) {
        return ShortRangePolicy.shortGun(role) && !withdrawing && !defensive && (!linked || unsupported);
    }

    boolean moving(UUID actor) { return moving.containsKey(actor); }

    boolean contact(UUID actor, Pillager p, Pillager other, CoverField field) {
        var leg = moving.get(actor);
        // At the corner a wall may still clip the line but no longer span a full cell between
        // the bodies. Finish only this leased step; any further step needs fresh obstruction.
        if (leg != null) return leg.opponent.equals(other.getUUID()) && SameCover.nearby(p.position(), other.position());
        return SameCover.opposite(p.position(), other.position(), field::hard);
    }

    static boolean ready(Role role, boolean fit, int rounds, boolean reload, boolean busy) {
        return ShortRangePolicy.shortGun(role) && fit && rounds > 0 && !reload && !busy;
    }

    private static boolean ready(Encounter e, Encounter.Member m, Pillager p, long now, boolean underway) {
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        return g != null && g.gunId() != null && ShortRangeCombat.validCloseGun(g.gunId().toString(), g.capacity(), g.magazine())
                && ready(m.role, TeamPhaseDirector.fit(p) && !m.wounded.active(), g.loadedRounds(),
                g.reloading() || m.reloadStarted >= 0, m.needsDraw || m.peek != null || m.hurtUntil > now
                || now < m.relocateUntil || TeamPhaseDirector.pinned(m, now) || p.isNoAi() || !p.isAlive()
                || e.withdrawing() || e.waiting() || e.paused() || e.reactingToFirstContact(now)
                || e.phase.openReloading(m.id) || e.phase.rejoining(m.id) || e.phase.exposing(m.id)
                || g.bolting() || g.needsBolt() || g.drawCooldownMs() > 0 || g.shootCooldownMs() > 0
                || now < m.nextShot || !underway && (!g.canFire() || p.isSprinting()));
    }

    void refresh(ServerLevel level, Encounter e, Map<UUID, UUID> contacts, long now) {
        pairs = contacts;
        retry.values().removeIf(t -> t <= now);
        if (moving.isEmpty()) return;
        for (var id : List.copyOf(moving.keySet())) {
            var leg = moving.get(id);
            var m = e.members.get(id);
            if (m == null) { moving.remove(id); continue; }
            var p = SquadManager.loaded(level, e, id);
            if (!leg.opponent.equals(pairs.get(id)) || now >= leg.until || p == null || !ready(e, m, p, now, true))
                finish(level, e, m, p, now, now >= leg.until ? "timeout" : "handoff");
        }
    }

    void interrupt(ServerLevel level, Encounter e, Encounter.Member m, long now) {
        if (moving.containsKey(m.id)) finish(level, e, m, null, now, "hazard"); // escape path owns navigation
    }

    private boolean finish(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String reason) {
        var leg = moving.remove(m.id);
        retry.put(m.id, now + 20);
        if (leg != null) {
            var manager = SquadManager.get(level);
            if (manager.occupancy.owns(e.id, m.id, leg.exit, true, now))
                CoverCoordinator.release(level, e, m, true, reason);
            if (p != null && m.peek == null) GunnerBrain.stop(m, p);
            TacticalTrace.log(level, e, m, "CQB_SORTIE_END", "reason", reason, "opponent", leg.opponent,
                    "steps", leg.visited.size());
        }
        return false;
    }

    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        UUID opponent = pairs.get(m.id);
        if (opponent == null || retry.containsKey(m.id)) return false;
        var manager = SquadManager.get(level);
        var rival = manager.squads.get(e.rival);
        var other = e.hostile(rival) ? SquadManager.loaded(level, rival, opponent) : null;
        var leg = moving.get(m.id);
        if (other == null || manager.arena.terrain() == null || !ready(e, m, p, now, leg != null)
                || Perception.visible(level, e, p, other, 6)) return finish(level, e, m, p, now, "handoff");
        var field = new CoverField(level, manager.arena.terrain());
        var here = foot(p);
        if (leg != null) {
            var target = new BlockPos(leg.exit.x(), leg.exit.y(), leg.exit.z());
            boolean arrived = leg.exit.equals(here);
            if (!manager.occupancy.owns(e.id, m.id, leg.exit, true, now)
                    || !HazardSensor.cool(level, target) || !field.walkable(leg.exit)
                    || !arrived && (p.getNavigation().isDone() || step(level, e, p, leg.exit, field, now) == null)
                    || !p.getNavigation().isDone() && !target.equals(p.getNavigation().getTargetPos()))
                return finish(level, e, m, p, now, "blocked");
            if (!arrived || !p.getNavigation().isDone() && p.position().distanceToSqr(CoverField.center(here)) > .09)
                return true;
        }
        var visited = leg == null ? new HashSet<Foot>() : new HashSet<>(leg.visited);
        boolean screened = leg == null ? SameCover.opposite(p.position(), other.position(), field::hard)
                : SameCover.turningCorner(p.position(), other.position(), field::hard);
        if (!screened || visited.contains(here))
            return finish(level, e, m, p, now, "separated");
        var dest = SameCover.exit(here, other.position(), visited,
                f -> step(level, e, p, f, field, now) != null, field::walkable, field::hard);
        if (dest == null) return finish(level, e, m, p, now, "no_exit");
        var path = step(level, e, p, dest, field, now);
        if (path == null || !CoverCoordinator.reserve(level, e, m, null, dest, now))
            return finish(level, e, m, p, now, "lease_denied");
        visited.add(here);
        moving.put(m.id, new Leg(opponent, dest, now + LEG, Set.copyOf(visited)));
        GunnerBrain.stop(m, p);
        GunnerBrain.stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
        if (!manager.occupancy.owns(e.id, m.id, dest, true, now)
                || !p.getNavigation().moveTo(path, MovementState.RUN.speedMultiplier()))
            return finish(level, e, m, p, now, "path_rejected");
        GunnerBrain.movement(m, p, MovementState.RUN);
        TacticalTrace.log(level, e, m, "CQB_SORTIE", "reason", e.captain == null ? "NO_COMMANDER" : "NO_LINK_OR_SUPPORT", "opponent", opponent,
                "from", here, "exit", dest, "step", visited.size(), "until", now + LEG);
        return true;
    }
}
