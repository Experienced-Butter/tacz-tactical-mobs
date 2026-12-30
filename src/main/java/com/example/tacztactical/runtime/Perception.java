package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WeaponObservation;
import com.example.tacztactical.runtime.catalog.GunCatalog;
import com.tacz.guns.api.item.IGun;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

final class Perception {
    private Perception() {}

    static boolean valid(ServerPlayer p) {
        return p != null && p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isCreative();
    }

    static boolean visible(ServerLevel level, Encounter e, Pillager mob, LivingEntity enemy, double range) {
        if (!CombatTarget.valid(level, e, mob, enemy) || enemy.isInvisible()
                || mob.distanceToSqr(enemy) > range * range) return false;
        return loadedBetween(level, mob.position(), enemy.position()) && mob.hasLineOfSight(enemy);
    }

    static boolean loadedBetween(ServerLevel level, Vec3 a, Vec3 b) {
        if (a.distanceToSqr(b) > 96 * 96) return false;
        BlockPos from = BlockPos.containing(Math.min(a.x, b.x), 0, Math.min(a.z, b.z));
        BlockPos to = BlockPos.containing(Math.max(a.x, b.x), 0, Math.max(a.z, b.z));
        return level.hasChunksAt(from, to);
    }

    static boolean inView(Vec3 look, Vec3 delta) {
        // Point blank or inside a 120-degree forward cone. Never bypass the blocker ray.
        return delta.lengthSqr() <= 9 || look.dot(delta) >= 0.5 * delta.length();
    }

    static void scan(ServerLevel level, Encounter e, Encounter.Member m, Pillager mob, long now) {
        boolean idle = e.target == null;
        LivingEntity enemy = CombatTarget.resolve(level, e);
        double range = m.role.needsWarningShot() ? 80 : 56;
        if (idle || !visible(level, e, mob, enemy, range)) {
            m.sight = null;
            if (!idle && (e.playerMode() || (e.lastSeen != null && now - e.seenAt < 30))) return;
            if (idle) range = m.role.needsWarningShot() ? 48 : 16;
            enemy = null;
            double best = range * range;
            int rays = 0;
            var candidates = CombatTarget.candidates(level, e);
            Vec3 look = mob.getViewVector(1F);
            for (int i = 0; i < candidates.size() && rays < 4; i++) {
                m.candidateCursor %= candidates.size();
                LivingEntity candidate = candidates.get(m.candidateCursor++);
                double d = mob.distanceToSqr(candidate);
                if (d > best || !inView(look, candidate.getEyePosition().subtract(mob.getEyePosition()))) continue;
                rays++;
                if (visible(level, e, mob, candidate, range) && d <= range * range * visibility(level, candidate)) {
                    best = d;
                    enemy = candidate;
                }
            }
            if (enemy == null) {
                if (e.state == CombatState.ALERT && now >= e.alertUntil) {
                    e.state = CombatState.PATROL;
                    TacticalTrace.log(level, e, m, "PATROL", "reason", "alert_expired");
                }
                return;
            }
            if (idle && m.role == Role.SNIPER && best > 16 * 16) {
                // Only this observer may pre-aim; no squad target, participant or fire authority.
                m.sight = enemy.getBoundingBox().getCenter();
                m.sightAt = now;
                e.state = CombatState.ALERT;
                e.alertUntil = now + 20;
                return;
            }
            if (enemy instanceof Pillager p) e.rival = SquadManager.get(level).owner(p).id;
        }
        observe(level, e, m, mob, enemy, now);
    }

    private static void observe(ServerLevel level, Encounter e, Encounter.Member m, Pillager mob, LivingEntity enemy, long now) {
        var previous = e.target;
        var earlier = e.command;
        e.engage(enemy.getUUID(), now);
        TacticalTrace.target(level, e, previous, earlier, "sight");
        if (m.sightAt < 0 || now - m.sightAt > 20) TacticalTrace.log(level, e, m, "SIGHT",
                "kind", e.targetKind, "targetDist", mob.distanceTo(enemy), "weaponClass", weapon(enemy.getMainHandItem()));
        e.lastSeen = enemy.position();
        e.seenAt = now;
        e.clue = null;
        Vec3 center = enemy.getBoundingBox().getCenter();
        m.targetSpeed = m.sight == null || now <= m.sightAt ? 0 : center.distanceTo(m.sight) / (now - m.sightAt);
        m.sight = center;
        m.sightAt = now;
        m.visibility = visibility(level, enemy);
        WeaponObservation report = new WeaponObservation(enemy.getUUID(), weapon(enemy.getMainHandItem()), now, m.visibility);
        m.local.observe(report);
        Pillager captain = SquadManager.loaded(level, e, e.captain);
        if (captain != null && captain.distanceToSqr(mob) < 40 * 40) e.reports.observe(report);
    }

    static boolean hit(ServerLevel level, Encounter e, Encounter.Member m, Pillager mob, LivingEntity attacker,
                    long now, long firedAt, String gunId) {
        if (e.playerMode()) {
            var previous = e.target;
            var earlier = e.command;
            e.engage(attacker.getUUID(), now);
            TacticalTrace.target(level, e, previous, earlier, "incoming_hit");
        }
        boolean counted = e.hit(attacker.getUUID(), m, classify(gunId), firedAt, now).counted();
        if (!counted || !attacker.getUUID().equals(e.target)) return counted;
        if (inView(mob.getViewVector(1F), attacker.getEyePosition().subtract(mob.getEyePosition()))
                && visible(level, e, mob, attacker, 56)) observe(level, e, m, mob, attacker, now);
        else if (e.lastSeen == null || now - e.seenAt > 10) {
            // The victim learns a sector, not the hidden shooter's distance, height or coordinates.
            Vec3 diff = attacker.position().subtract(mob.position());
            double sector = Math.round(Math.atan2(diff.z, diff.x) / (Math.PI / 4)) * (Math.PI / 4);
            e.lastSeen = null;
            e.seenAt = now;
            e.clue = mob.position().add(12 * Math.cos(sector), 0, 12 * Math.sin(sector));
        }
        return counted;
    }

    private static WeaponCategory weapon(ItemStack stack) {
        if (!(stack.getItem() instanceof IGun gun)) return WeaponCategory.UNKNOWN;
        var id = gun.getGunId(stack);
        return classify(id == null ? null : id.toString());
    }

    static WeaponCategory classify(String gunId) {
        return WeaponCategory.valueOf(GunCatalog.classify(gunId).name());
    }

    private static double visibility(ServerLevel level, LivingEntity enemy) {
        double visibility = enemy.isCrouching() ? 0.85 : 1;
        for (int dy = 0; dy <= 1; dy++) {
            var state = level.getBlockState(enemy.blockPosition().above(dy));
            if (state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN)
                    || state.is(Blocks.VINE) || state.is(BlockTags.CROPS) || state.is(BlockTags.LEAVES)) visibility -= 0.28;
        }
        return Math.max(0.35, visibility);
    }
}
