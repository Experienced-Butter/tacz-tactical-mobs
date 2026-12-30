package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.NearMissPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Server-thread sampled projectile segments against nearby squad members. No client prediction. */
final class NearMissSensor {
    private final Map<UUID, Vec3> previous = new HashMap<>();

    void tick(ServerLevel level, SquadManager manager, long now) {
        double penalty = TacticalConfig.nearMissPeekPenaltyTicks();
        for (var e : manager.squads.values()) {
            for (var m : e.members.values()) {
                m.nearMissStress = NearMissPolicy.decay(m.nearMissStress);
            }
        }
        manager.trackedProjectiles.removeIf(id -> !(level.getEntity(id) instanceof Projectile));
        for (UUID id : manager.trackedProjectiles) {
            if (!(level.getEntity(id) instanceof Projectile projectile) || projectile.isRemoved()) {
                previous.remove(id);
                continue;
            }
            Vec3 nowPos = projectile.position();
            Vec3 before = previous.getOrDefault(id, nowPos.subtract(projectile.getDeltaMovement()));
            previous.put(id, nowPos);
            var owner = projectile.getOwner();
            for (var e : manager.squads.values()) {
                if (!e.arena && e.paused() || e.waiting()) continue;
                for (var m : e.members.values()) {
                    Pillager p = SquadManager.loaded(level, e, m.id);
                    if (p == null || !p.isAlive() || owner == p) continue;
                    if (owner instanceof Pillager shooter && manager.owner(shooter) == e) continue;
                    AABB body = p.getBoundingBox().inflate(NearMissPolicy.PRESSURE_RADIUS_BLOCKS).inflate(0, .35, 0);
                    if (body.clip(before, nowPos).isEmpty()) continue;
                    double weight = Math.max(0, TacticalConfig.nearMissPeekPenaltyTicks() <= 0 ? 0 : 1);
                    long nextHold = NearMissPolicy.holdUntil(m.nearMissStress, weight, now, m.peekHoldUntil, penalty);
                    m.nearMissStress = NearMissPolicy.record(m.nearMissStress, weight, now, m.peekHoldUntil, penalty);
                    m.peekHoldUntil = Math.max(m.peekHoldUntil, nextHold);
                    m.nearMisses++;
                    if (now >= m.nearMissTraceAt) {
                        m.nearMissTraceAt = now + 10;
                        TacticalTrace.log(level, e, m, "NEAR_MISS_PRESSURE", "bullets", m.nearMisses,
                                "stress", m.nearMissStress, "holdUntil", m.peekHoldUntil,
                                "delayTicks", Math.max(0, m.peekHoldUntil - now), "penaltyPerStress", penalty);
                    }
                }
            }
        }
        // Previous positions of bullets which despawned without leave event are bounded by tracking set.
        if (previous.size() > manager.trackedProjectiles.size() + 32) previous.keySet().retainAll(manager.trackedProjectiles);
    }
}
