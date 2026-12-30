package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.doctrine.DoctrineProfile;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Local decisions use only a sampled sight point or a remembered clue, never the target entity. */
final class GunnerBrain {
    private GunnerBrain() {}

    static void tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, int index) {
        if (p.getNavigation().isDone()) movement(m, p, MovementState.WALK);
        boolean sighted = m.sight != null && now - m.sightAt <= 10;
        if (e.target == null) {
            if (sighted && m.role == Role.SNIPER) {
                stop(m, p);
                look(p, m.sight);
                stance(m, p, true, true);
            } else {
                stance(m, p, false, m.role == Role.BOUNTY_HUNTER);
                if (m.role != Role.BOUNTY_HUNTER && now >= m.nextMove) {
                    m.nextMove = now + 70 + p.getRandom().nextInt(50);
                    move(level, m, p, e.anchor.add(p.getRandom().nextInt(11) - 5, 0, p.getRandom().nextInt(11) - 5), false);
                }
            }
            return;
        }
        Pillager captain = SquadManager.loaded(level, e, e.captain);
        boolean linked = captain != null && captain.distanceToSqr(p) <= 40 * 40;
        OrderType order = e.command != null && e.command.canStart(now, captain != null, linked)
                ? e.command.type() : OrderType.HOLD;
        var advice = TacticAdvisor.advise((linked ? e.reports : m.local).primary(now));
        Vec3 contact = sighted ? m.sight : e.lastSeen != null ? e.lastSeen : e.clue;
        if (contact == null) { halt(m, p); return; }
        if (now >= m.nextMove) {
            m.nextMove = now + (e.profile.aggression() >= .75 ? 12 : 16) + m.slot % 4;
            position(level, e, m, p, contact, sighted, advice, order, now, index);
        }
        if (!m.movement.canShoot() || p.isSprinting()) {
            stance(m, p, false, false);
            m.aimSince = -1;
            m.burst = 0;
            return;
        }
        look(p, contact);
        boolean stationary = p.getNavigation().isDone() && p.getDeltaMovement().horizontalDistanceSqr() < 0.003;
        boolean aim = sighted && (stationary || (m.role != Role.MACHINE_GUNNER && !m.role.needsWarningShot()))
                && now >= m.relocateUntil;
        stance(m, p, aim, m.role.needsWarningShot() && stationary && contact.distanceToSqr(p.position()) > 12 * 12);
        if (!aim) {
            m.aimSince = -1;
            m.burst = 0;
            if (Math.floorMod(now + m.slot, 20) == 0) FireControl.service(level, e, m, p, now, true);
            return;
        }
        if (m.aimSince < 0) {
            m.aimSince = now;
            TacticalTrace.log(level, e, m, "AIM_WAIT", "order", order, "targetDist", p.position().distanceTo(contact),
                    "prone", m.prone, "stationary", stationary);
        }
        if (now >= m.nextShot) FireControl.fire(level, e, m, p, now, advice, order, !stationary);
    }

    private static void position(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 contact,
                                 boolean sighted, TacticAdvisor.Advice advice, OrderType order, long now, int index) {
        Vec3 here = p.position();
        if (e.withdrawing()) {
            if (WithdrawalPolicy.movementForLeg(index, e.leg) == MovementState.RUN && here.distanceToSqr(e.rear) > 9) {
                move(level, m, p, e.rear, true);
            } else stop(m, p);
            return;
        }
        Vec3 away = SquadTactics.away(here, contact);
        int side = ((m.slot + m.shots / 3) & 1) == 0 ? 1 : -1;
        Vec3 flank = new Vec3(away.z * side, 0, -away.x * side);
        double distance = here.distanceTo(contact);
        if (SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) {
            if (m.fallback == null) {
                m.fallback = cover(level, p, here.add(away.scale(7)), contact, flank);
                Vec3 rear = SquadTactics.surface(level, m.fallback);
                if (rear != null && Math.abs(rear.y - here.y) <= 3 && SquadTactics.reachable(level, p, rear)) {
                    m.fallback = rear;
                    m.fallbackUntil = now + 80;
                    TacticalTrace.log(level, e, m, "RETREAT_REAR", "goal", rear, "until", m.fallbackUntil, "health", p.getHealth());
                } else m.fallback = here; // No real route: hold. Never pick a new point every frame.
            }
            if (now < m.fallbackUntil && here.distanceToSqr(m.fallback) > 4) move(level, m, p, m.fallback, true);
            else stop(m, p);
            return;
        }
        if (now < e.holdUntil) { stop(m, p); return; }
        if (now < m.relocateUntil) {
            Vec3 destination = cover(level, p, here.add(flank.scale(3)), contact, flank);
            move(level, m, p, destination, true);
            TacticalTrace.log(level, e, m, "RELOCATE", "goal", destination, "until", m.relocateUntil,
                    "moving", !p.getNavigation().isDone(), "order", order);
            m.nextMove = m.relocateUntil;
            return;
        }
        if (!sighted) {
            boolean scout = order == OrderType.SCOUT && m.role == Role.ASSAULTER && e.scoutPoint != null;
            Vec3 goal = scout ? e.scoutPoint : contact.add(flank.scale(1 + m.slot % 4));
            if (here.distanceToSqr(goal) < 4) goal = contact.add(flank.scale(-4));
            move(level, m, p, goal, scout || distance > 24);
            return;
        }
        switch (m.role) {
            case SHOTGUNNER -> {
                if (distance > 6) move(level, m, p, contact.add(away.scale(4)).add(flank.scale(2)), distance > 11);
                else stop(m, p);
            }
            case ASSAULTER -> {
                boolean push = e.profile.aggression() >= .75 && !advice.keepDistance();
                int spacing = push ? 5 : e.profile.caution() >= .8 ? 13 : 7;
                Vec3 goal = contact.add(away.scale(spacing)).add(flank.scale(order == OrderType.FLANK || push ? 9 : 5));
                move(level, m, p, goal, distance > 15);
            }
            case MACHINE_GUNNER -> stop(m, p);
            case SNIPER, BOUNTY_HUNTER -> {
                if (distance < 9 && here.distanceToSqr(e.anchor) < 12 * 12) move(level, m, p, here.add(away.scale(6)), true);
                else stop(m, p);
            }
            case RIFLEMAN, CAPTAIN -> {
                int preferred = preferredRange(e.profile, advice);
                boolean stepBack = advice.keepDistance() && distance < 13 || e.profile.caution() >= .8 && distance < 18;
                if (stepBack && here.distanceToSqr(e.anchor) < 12 * 12) {
                    move(level, m, p, here.add(away.scale(4)).add(flank.scale(2)), false);
                } else if (distance > preferred + 8) {
                    Vec3 goal = contact.add(away.scale(preferred));
                    if (order == OrderType.FLANK) goal = goal.add(flank.scale(5));
                    move(level, m, p, goal, distance > 40);
                } else if (m.role == Role.CAPTAIN && e.profile.aggression() < .75 && here.distanceToSqr(e.anchor) > 7 * 7) {
                    move(level, m, p, e.anchor, false);
                } else stop(m, p);
            }
        }
    }

    /** Even an assault team respects a positively identified close-range threat. */
    static int preferredRange(DoctrineProfile profile, TacticAdvisor.Advice advice) {
        int range = (int) Math.round((2.0 * profile.preferredRangeBlocks() + advice.preferredRangeBlocks()) / 3.0);
        return advice.keepDistance() ? Math.max(range, advice.preferredRangeBlocks()) : range;
    }

    /** Two candidate rays at most per reposition. Prefer hard cover; otherwise retain a lateral move. */
    private static Vec3 cover(ServerLevel level, Pillager p, Vec3 fallback, Vec3 contact, Vec3 flank) {
        for (int sign : new int[]{1, -1}) {
            Vec3 candidate = SquadTactics.surface(level, fallback.add(flank.scale(2 * sign)));
            if (candidate == null || !Perception.loadedBetween(level, candidate, contact)) continue;
            var ray = level.clip(new ClipContext(candidate.add(0, 1.3, 0), contact, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p));
            if (ray.getType() == HitResult.Type.BLOCK && ray.getLocation().distanceToSqr(candidate) < 16) return candidate;
        }
        return fallback;
    }

    private static void move(ServerLevel level, Encounter.Member m, Pillager p, Vec3 destination, boolean run) {
        Vec3 delta = destination.subtract(p.position());
        if (delta.lengthSqr() > 14 * 14) destination = p.position().add(delta.normalize().scale(14));
        Vec3 goal = SquadTactics.surface(level, destination);
        if (goal == null || p.position().distanceToSqr(goal) < 1 || !Perception.loadedBetween(level, p.position(), goal)
                || !HazardSensor.cool(level, BlockPos.containing(goal))) {
            stop(m, p);
            return;
        }
        MovementState mode = run ? MovementState.RUN : MovementState.WALK;
        if (p.getNavigation().moveTo(goal.x, goal.y, goal.z, mode.speedMultiplier())) movement(m, p, mode);
        else stop(m, p);
    }

    private static void look(Pillager p, Vec3 point) {
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30F, 25F);
    }

    static void movement(Encounter.Member m, Pillager p, MovementState mode) {
        if (m.movement != mode && p.level() instanceof ServerLevel level && TacticalTrace.enabled()) {
            Encounter e = SquadManager.get(level).owner(p);
            if (e != null) TacticalTrace.log(level, e, m, "MOVE_MODE", "from", m.movement, "to", mode, "pos", p.position(),
                    "issuedOrder", e.command == null ? null : e.command.type());
        }
        m.movement = mode;
        if (p.isSprinting() != (mode == MovementState.RUN)) p.setSprinting(mode == MovementState.RUN);
    }

    private static void stop(Encounter.Member m, Pillager p) {
        if (!p.getNavigation().isDone()) p.getNavigation().stop();
        movement(m, p, MovementState.WALK);
    }

    static void stance(Encounter.Member m, Pillager p, boolean aiming, boolean prone) {
        if (m.prone != prone && TaczGunAdapter.setProne(p, prone)) m.prone = prone;
        if (m.aiming != aiming && TaczGunAdapter.setAiming(p, aiming)) m.aiming = aiming;
    }

    static void halt(Encounter.Member m, Pillager p) {
        stop(m, p);
        stance(m, p, false, false);
        m.forgetContact();
    }

    /** Loaded by a bystander: take short defensive walks, without seeking or shooting. */
    static void guard(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (m.nextGuard == 0) {
            halt(m, p);
            m.nextGuard = now + 1 + m.slot * 3;
        }
        if (now < m.nextGuard) return;
        m.nextGuard = now + 70 + p.getRandom().nextInt(30);
        Vec3 point = e.anchor.add(p.getRandom().nextInt(9) - 4, 0, p.getRandom().nextInt(9) - 4);
        move(level, m, p, point, false);
    }
}
