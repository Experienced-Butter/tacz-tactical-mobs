package com.example.tacztactical.runtime;

import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** One transient personal aim per encounter. No reports, team orders, shot counters or support receipts. */
final class MonsterDefense {
    private UUID shooter, victim;
    private long sampleAt = -1, raisedAt, retryAt;

    private record Sight(Mob mob, Vec3 point, double distanceSq) {}

    // PATROL has no formal opponent. Do not create or borrow PvP intelligence for a monster.
    static TacticAdvisor.Advice aimAdvice(Encounter.Member m, long now) {
        return m.local == null ? TacticAdvisor.CAUTIOUS_MID : TacticAdvisor.advise(m.local.primary(now));
    }

    boolean tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        // GunnerBrain samples a missing loadout before dispatch. No sample means no trigger.
        if (m.weapon == null) return release(m, p);
        if (p.level() != level || p.isRemoved()) return false;
        if (now < retryAt || shooter != null && sampleAt >= now - 1 && !m.id.equals(shooter)) return false;
        if (m.id.equals(shooter) && sampleAt == now) return true; // A repeated callback cannot restart the aim delay.
        boolean tracking = m.id.equals(shooter) && sampleAt == now - 1;
        if (!tracking && Math.floorMod(now + m.slot, 5) != 0) return false;
        boolean active = !e.waiting() && !e.paused() && !e.withdrawing() && !e.reactingToFirstContact(now)
                && (!e.arena || SquadManager.get(level).arena.fighting()) && p.isAlive() && !p.isNoAi();
        boolean busy = m.needsDraw || m.peek != null || now < m.nextShot || now < m.relocateUntil
                || now < m.hurtUntil || now < m.fallbackUntil
                || e.phase.openReloading(m.id) || e.phase.rejoining(m.id) || e.phase.exposing(m.id)
                || m.sight != null && now - m.sightAt <= 10 || m.role.needsWarningShot() && !m.warned
                || e.target != null && !p.getNavigation().isDone();
        if (!active || busy || WoundedCombat.critical(p) || m.wounded.active() || !m.movement.canShoot()
                || p.isSprinting() || m.reloadStarted >= 0 || !TaczGunAdapter.unlocked(p)) return release(m, p);

        Sight seen = nearest(level, e, m, p, tracking ? victim : null);
        if (seen == null) return release(m, p);
        var gun = TaczGunAdapter.snapshot(p).orElse(null);
        if (gun == null || gun.gunId() == null) return release(m, p);
        if (!MonsterDefensePolicy.available(active, busy, m.wounded.active(), p.isSprinting(),
                gun.reloading() || gun.bolting() || gun.needsBolt() || gun.drawCooldownMs() > 0,
                gun.loadedRounds(), gun.canFire(), gun.shootCooldownMs())) {
            if (!e.arena && (gun.needsBolt() || gun.loadedRounds() == 0))
                FireControl.service(level, e, m, p, now, false);
            return release(m, p);
        }

        FireControl.observeLoadout(level, e, m, gun);
        GunnerBrain.stop(m, p);
        GunnerBrain.stance(m, p, true, m.prone);
        if (!m.aiming) return release(m, p);
        m.aimSince = -1; // A player/rival must earn its own aim delay again.
        var point = seen.point();
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
        if (!tracking) {
            shooter = m.id;
            victim = seen.mob().getUUID();
            raisedAt = now;
        }
        sampleAt = now;
        int delay = FireControl.delay(e, m, aimAdvice(m, now), false);
        if (now - raisedAt < delay) return true;

        // Single checked shot, not a team burst. TaCZ owns the projectile, ammo, cycling and actual damage.
        var delta = point.subtract(p.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        Vec3 end = p.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(delta.length()));
        if (!seen.mob().getBoundingBox().contains(end) || !safe(level, e, p, seen.mob(), end)) return release(m, p);
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(pitch);
        var result = TaczGunAdapter.shoot(p, yaw, pitch);
        retryAt = now + 4;
        if (result == TaczGunAdapter.Shot.SUCCESS) {
            m.nextShot = now + 4;
            TacticalTrace.log(level, e, m, "FIRE", "intent", "MONSTER_DEFENCE", "weapon", m.weapon,
                    "result", result, "victimAim", TacticalTrace.code(victim), "aimPoint", point,
                    "targetDist", delta.length(), "roundsBefore", gun.loadedRounds());
        } else if (result == TaczGunAdapter.Shot.NOT_DRAW) m.needsDraw = true;
        release(m, p);
        return true;
    }

    private boolean release(Encounter.Member m, Pillager p) {
        if (m.id.equals(shooter)) {
            shooter = victim = null;
            GunnerBrain.stance(m, p, false, m.prone);
        }
        return false;
    }

    private static Sight nearest(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, UUID lock) {
        boolean engaged = e.target != null;
        int range = Math.min(FireControl.range(m.role, e.environment),
                engaged ? MonsterDefensePolicy.CLOSE : MonsterDefensePolicy.RANGE);
        Sight best = null;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(range),
                candidate -> (lock == null || lock.equals(candidate.getUUID()))
                        && MonsterDefensePolicy.defendAgainst(candidate.getClass(),
                        net.minecraft.world.entity.EntityType.getKey(candidate.getType()).getNamespace()))) {
            if (mob.isRemoved() || mob.isSpectator() || mob.isInvisible() || !level.hasChunkAt(mob.blockPosition())) continue;
            double d = p.distanceToSqr(mob);
            if (d > range * range || best != null && d >= best.distanceSq()) continue;
            if (!Perception.inView(p.getLookAngle(), mob.getEyePosition().subtract(p.getEyePosition()))
                    || !Perception.loadedBetween(level, p.position(), mob.position()) || !p.hasLineOfSight(mob)) continue;
            if (!mob.isAlive() || !mob.isAttackable() || mob.isInvulnerable() || p.isAlliedTo(mob)) continue;
            // Only inspect motion after personal LOS. Falling alone does not constitute an approach.
            Vec3 toward = p.position().subtract(mob.position());
            double speed = mob.getDeltaMovement().dot(new Vec3(toward.x, 0, toward.z).normalize());
            if (!MonsterDefensePolicy.threat(d, range, speed, engaged)) continue;
            Vec3 point = FireControl.visiblePoint(level, e, p, mob.getBoundingBox(), range, null);
            if (point != null && unobstructed(level, p, mob, point)) best = new Sight(mob, point, d);
        }
        return best;
    }

    private static boolean safe(ServerLevel level, Encounter e, Pillager p, Mob mob, Vec3 point) {
        return FireControl.lane(level, e, p, point) && unobstructed(level, p, mob, point);
    }

    /** Avoid bystanders and either tactical faction, not only the shooter's roster. */
    private static boolean unobstructed(ServerLevel level, Pillager p, Mob mob, Vec3 end) {
        var start = p.getEyePosition();
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(.16),
                other -> other != p && other != mob && other.isAlive() && !other.isSpectator()
                        && FireControl.crossesAlly(start, end, other.getBoundingBox())).isEmpty();
    }
}
