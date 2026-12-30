package com.example.tacztactical.runtime;

import com.example.tacztactical.core.AccuracyModel;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

final class FireControl {
    private FireControl() {}

    /** Service a real gun; do not overwrite the stack or fabricate a damage event. */
    static boolean service(Encounter.Member m, Pillager p, long now, boolean safeWindow) {
        var state = TaczGunAdapter.snapshot(p).orElse(null);
        if (state == null) {
            m.needsDraw = true;
            m.nextDraw = now + 40;
            return false;
        }
        if (state.reloading() || state.bolting() || state.drawCooldownMs() > 0) return false;
        if (state.needsBolt()) {
            TaczGunAdapter.bolt(p);
            return false;
        }
        boolean empty = state.loadedRounds() == 0;
        if (empty || (safeWindow && state.loadedRounds() * 3 < state.capacity() && m.role != Role.MACHINE_GUNNER)) {
            boolean started = empty ? TaczGunAdapter.requestReload(p) : TaczGunAdapter.requestTacticalReload(p);
            if (started) {
                m.reloads++;
                m.aimSince = -1;
                m.burst = 0;
                int window = m.role != Role.MACHINE_GUNNER ? 12 : m.reloads % 3 == 0 ? 600 : 120;
                m.nextShot = Math.max(m.nextShot, now + window);
            }
            return false;
        }
        // The warning is a made-up effect, so it must not bypass the real gun's readiness.
        if (m.role.needsWarningShot() && !m.warned && !state.canFire()) return false;
        return state.shootCooldownMs() <= 0;
    }

    static void fire(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                     TacticAdvisor.Advice advice, OrderType order, boolean walking) {
        if (!m.movement.canShoot() || p.isSprinting() || m.sight == null || e.target == null || e.waiting() || e.paused()
                || m.aimSince < 0 || now < m.nextShot || now - m.sightAt > 10 || m.needsDraw) return;
        int aimTicks = Math.clamp(now - m.aimSince, 0, 600);
        boolean suppress = order == OrderType.SUPPRESS || e.withdrawing() || m.role == Role.MACHINE_GUNNER
                || order == OrderType.HOLD && m.role == Role.RIFLEMAN && e.profile.suppressionBias() >= .8;
        int delay = m.role.needsWarningShot() ? 24 : suppress ? 7 : advice.cautiousPeek() ? 14 : 10;
        if (!suppress && !m.role.needsWarningShot() && e.profile.caution() >= .8) delay += 3;
        if (aimTicks < delay) return;
        m.nextShot = now + 2;
        if (!service(m, p, now, false)) return;
        LivingEntity target = CombatTarget.resolve(level, e);
        double range = switch (m.role) {
            case SHOTGUNNER -> 12;
            case ASSAULTER -> 21;
            case SNIPER, BOUNTY_HUNTER -> 80;
            default -> 52;
        };
        if (!Perception.visible(level, e, p, target, range)) return;
        Vec3 point = target.getBoundingBox().getCenter();
        if (m.role == Role.MACHINE_GUNNER) {
            // Sweep the latest observed lane instead of following the victim's head every round.
            Vec3 axis = SquadTactics.away(p.position(), m.sight);
            double sweep = Math.sin(m.shots * 0.6) * 1.4;
            point = m.sight.add(axis.z * sweep, 0, -axis.x * sweep);
        }
        Vec3 delta = point.subtract(p.getEyePosition());
        var input = new AccuracyModel.Input(m.role, m.role.defaultWeapon(), delta.length(), m.targetSpeed,
                aimTicks, m.visibility, now < m.hurtUntil ? 1 : 0, 1 - SquadTactics.health(p), walking, m.burst, !m.warned);
        var aim = AccuracyModel.sample(input, ThreadLocalRandom.current());
        if (!aim.allowLiveRound()) {
            warn(level, p, point, Math.signum(aim.yawDegrees()));
            m.warned = true;
            m.nextShot = now + 54;
            relocate(m, now, 22);
            return;
        }
        float yaw = (float) (Math.toDegrees(Math.atan2(-delta.x, delta.z)) + aim.yawDegrees());
        float pitch = (float) Math.clamp(-Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()))
                + aim.pitchDegrees(), -90.0, 90.0);
        p.setYRot(yaw);
        p.setYHeadRot(yaw);
        p.setXRot(pitch);
        switch (TaczGunAdapter.shoot(p, yaw, pitch)) {
            case SUCCESS -> {
                m.shots++;
                m.burst++;
                int length = switch (m.role) {
                    case SNIPER, BOUNTY_HUNTER, SHOTGUNNER -> 1;
                    case MACHINE_GUNNER -> 30;
                    case ASSAULTER -> 5;
                    default -> suppress ? 9 : 3;
                };
                if (m.burst >= length) {
                    m.burst = 0;
                    m.aimSince = -1;
                    m.nextShot = now + (m.role.needsWarningShot() ? 48 : suppress ? 8 : 18);
                    if (m.role.needsWarningShot()) relocate(m, now, 20);
                    else if (!suppress && (m.role == Role.RIFLEMAN || m.role == Role.CAPTAIN)
                            && (advice.reposition() || m.shots % 6 == 0)) relocate(m, now, 14);
                }
            }
            case NEED_BOLT -> TaczGunAdapter.bolt(p);
            case NO_AMMO -> service(m, p, now, false);
            case NOT_DRAW -> m.needsDraw = true;
            case ID_NOT_EXIST, NOT_GUN, INVALID_SHOOTER, UNKNOWN_FAIL -> m.nextShot = now + 40;
            default -> { /* TaCZ still owns cooldown, drawing, cycling, and cancelled shots. */ }
        }
    }

    private static void relocate(Encounter.Member m, long now, int ticks) {
        m.aimSince = -1;
        m.nextMove = now + 1;
        m.relocateUntil = now + ticks;
    }

    /** Pure sound and tracer. No projectile can hit a different player, animal or destructible block. */
    private static void warn(ServerLevel level, Pillager p, Vec3 point, double side) {
        Vec3 start = p.getEyePosition();
        Vec3 away = SquadTactics.away(start, point);
        Vec3 end = point.add(away.z * 2 * side, 0.6, -away.x * 2 * side);
        level.playSound(null, p.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 4F, 0.65F);
        level.sendParticles(ParticleTypes.FLASH, start.x, start.y, start.z, 1, 0, 0, 0, 0);
        for (int i = 1; i <= 12; i++) {
            Vec3 step = start.lerp(end, i / 12.0);
            level.sendParticles(ParticleTypes.CRIT, step.x, step.y, step.z, 2, 0.05, 0.05, 0.05, 0.01);
        }
        level.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 10, 0.15, 0.15, 0.15, 0.04);
    }
}
