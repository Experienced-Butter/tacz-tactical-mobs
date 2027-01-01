package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WeaponObservation;
import com.example.tacztactical.core.situation.ImpactBearing;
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

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

final class Perception {
    /** Arena squads start alert to a rival force, so passive idle eyesight is not used there. */
    static final double ARENA_SIGHT_RANGE = 56, ARENA_SPECIALIST_SIGHT_RANGE = 80;
    private Perception() {}

    static boolean valid(ServerPlayer p) {
        return p != null && p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isCreative();
    }

    static boolean visible(ServerLevel level, Encounter e, Pillager mob, LivingEntity enemy, double range) {
        return canTrace(level, e, mob, enemy, range) && mob.hasLineOfSight(enemy);
    }

    /** Preflight only. Never use this predicate as visibility or permission to fire. */
    static boolean canTrace(ServerLevel level, Encounter e, Pillager mob, LivingEntity enemy, double range) {
        if (!CombatTarget.valid(level, e, mob, enemy) || enemy.isInvisible()
                || mob.distanceToSqr(enemy) > range * range) return false;
        return loadedBetween(level, mob.position(), enemy.position());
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

    /** Sight envelope only. FireControl still applies the shorter weapon/environment envelope. */
    static double scanRange(boolean arena, Role role, boolean idle) {
        if (arena) return role.needsWarningShot() ? ARENA_SPECIALIST_SIGHT_RANGE : ARENA_SIGHT_RANGE;
        if (idle) return role.needsWarningShot() ? 48 : 16;
        return role.needsWarningShot() ? 80 : 56;
    }

    /** Bounded, rotating human-only check. Distance is a prefilter, never evidence of contact. */
    static <T> T closePlayer(Encounter e, Encounter rival, Encounter.Member m, Function<UUID, T> loaded,
                             ToDoubleFunction<T> distance, Predicate<T> sees) {
        if (!e.arena || !e.hostile(rival) || rival.humans.isEmpty()) return null;
        var ids = List.copyOf(rival.humans);
        T best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < Math.min(4, ids.size()); i++) {
            m.playerCursor %= ids.size();
            UUID id = ids.get(m.playerCursor++);
            if (id.equals(e.target) || !CombatTarget.isOpponent(e, rival, id)) continue;
            T player = loaded.apply(id);
            if (player == null) continue;
            double d = distance.applyAsDouble(player);
            if (d < nearest && FocusPolicy.immediateThreat(d) && sees.test(player)) {
                nearest = d;
                best = player;
            }
        }
        return best;
    }

    static void scan(ServerLevel level, Encounter e, Encounter.Member m, Pillager mob, long now) {
        boolean idle = e.target == null;
        LivingEntity enemy = CombatTarget.resolve(level, e);
        double range = scanRange(e.arena, m.role, false);
        boolean visibleLock = !idle && visible(level, e, mob, enemy, range);
        if (e.arena && e.rival != null && e.state != CombatState.ENDED) {
            // A hit sector or a roster refresh is not a visual acquisition, even with a clear ray behind us.
            if (enemy instanceof ServerPlayer) {
                if (visibleLock && e.lastSeen == null)
                    visibleLock = inView(mob.getViewVector(1F), enemy.getEyePosition().subtract(mob.getEyePosition()));
                if ((e.settlingFocus(now) && (e.lastSeen != null || e.clue != null))
                        || (visibleLock && FocusPolicy.immediateThreat(mob.distanceTo(enemy)))) {
                    if (visibleLock) observe(level, e, m, mob, enemy, now);
                    else m.sight = null;
                    return;
                }
            }
            // Before visibleLock, team reports or stalled-focus gates can starve a close intruder.
            var rival = SquadManager.get(level).squads.get(e.rival);
            if (rival != null && !rival.humans.isEmpty()) {
                double sight = range;
                double reach = Math.min(sight, FireControl.range(m.role, e.environment));
                ServerPlayer close = closePlayer(e, rival, m, id -> CombatTarget.activePlayer(level, rival, id), mob::distanceTo,
                        p -> inView(mob.getViewVector(1F), p.getEyePosition().subtract(mob.getEyePosition()))
                                && visible(level, e, mob, p, reach)
                                && mob.distanceToSqr(p) <= sight * sight * visibility(level, p));
                if (close != null) {
                    observe(level, e, m, mob, close, now);
                    return;
                }
            }
        }
        boolean teamSight = e.lastSeen != null && e.seenAt >= 0 && now >= e.seenAt && now - e.seenAt < 30;
        // A continuously refreshed team report must not starve a different observer who
        // cannot personally see that target. Use only the report for proximity in that case.
        if (!idle && e.arena && !e.playerMode() && e.rival != null && e.state == CombatState.ENGAGED
                && IndependentSight.mayInspect(visibleLock, e.captain == null, teamSight,
                    visibleLock ? FocusPolicy.immediateThreat(mob.distanceTo(enemy))
                            : teamSight && FocusPolicy.immediateThreat(mob.position().distanceTo(e.lastSeen)))
                && e.phase.canSearchAlternate(level, e, m, mob, now)) {
            var roster = CombatTarget.candidates(level, e);
            int fireRange = FireControl.range(m.role, e.environment);
            double searchRange = Math.min(range, fireRange);
            double sightSquared = range * range;
            var look = mob.getViewVector(1F);
            int index = StalledFocusRecovery.alternate(roster, m.candidateCursor, enemy,
                    c -> inView(look, c.getEyePosition().subtract(mob.getEyePosition()))
                            && visible(level, e, mob, c, searchRange)
                            && mob.distanceToSqr(c) <= sightSquared * visibility(level, c),
                    c -> FireControl.visiblePoint(level, e, mob, c.getBoundingBox(), fireRange, null) != null);
            if (!roster.isEmpty()) m.candidateCursor = (m.candidateCursor + Math.min(4, roster.size())) % roster.size();
            if (index >= 0) {
                var replacement = roster.get(index);
                TacticalTrace.log(level, e, m, "ARENA_FOCUS_RECOVERY", "previous", TacticalTrace.code(e.target),
                        "next", TacticalTrace.code(replacement.getUUID()), "range", fireRange, "visibleLock", visibleLock);
                observe(level, e, m, mob, replacement, now);
                return;
            }
        }
        if (!visibleLock) {
            m.sight = null;
            if (!idle && (e.playerMode() || (e.lastSeen != null && now - e.seenAt < 30))) return;
            range = scanRange(e.arena, m.role, idle);
            LivingEntity alreadyChecked = enemy;
            enemy = null;
            double best = range * range;
            int rays = 0;
            var candidates = CombatTarget.candidates(level, e);
            Vec3 look = mob.getViewVector(1F);
            for (int i = 0; i < candidates.size() && rays < 4; i++) {
                m.candidateCursor %= candidates.size();
                LivingEntity candidate = candidates.get(m.candidateCursor++);
                if (candidate == alreadyChecked) continue;
                double d = mob.distanceToSqr(candidate);
                if (d > best || !inView(look, candidate.getEyePosition().subtract(mob.getEyePosition()))) continue;
                if (!canTrace(level, e, mob, candidate, range)) continue;
                rays++;
                if (mob.hasLineOfSight(candidate) && d <= range * range * visibility(level, candidate)) {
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
            if (idle && !e.arena && m.role == Role.SNIPER && best > 16 * 16) {
                // Outside tests, a lone overwatch observer may pre-aim without opening the squad fight.
                m.sight = enemy.getBoundingBox().getCenter();
                m.sightAt = now;
                e.state = CombatState.ALERT;
                e.alertUntil = now + 20;
                return;
            }
            if (enemy instanceof Pillager p) e.rival = SquadManager.get(level).owner(p).id;
        }
        if (!idle && e.arena && enemy.getUUID() != null && !enemy.getUUID().equals(e.target)
                && CombatTarget.resolve(level, e) != null
                && !FocusPolicy.maySwitchArenaTarget(now, e.seenAt)
                && !FocusPolicy.immediateThreat(Math.sqrt(mob.distanceToSqr(enemy)))) {
            secondary(level, e, m, mob, enemy, now);
            return;
        }
        observe(level, e, m, mob, enemy, now);
    }

    /** A non-focus enemy is still a real threat to this observer's cover, just not a new team target yet. */
    private static void secondary(ServerLevel level, Encounter e, Encounter.Member m, Pillager mob,
                                  LivingEntity enemy, long now) {
        // WeaponKnowledge is keyed to the squad's single primary opponent and rejects any other
        // UUID. A secondary contact belongs only in cover threat memory, never in that ledger.
        e.cover.remember(enemy.getUUID(), CoverCoordinator.point(enemy.getEyePosition()), now);
        if (m.secondarySightAt < 0 || now < m.secondarySightAt || now - m.secondarySightAt > 20) {
            m.secondarySightAt = now;
            var owner = enemy instanceof Pillager pillager ? SquadManager.get(level).owner(pillager) : null;
            TacticalTrace.log(level, e, m, "SIGHT_SECONDARY", "targetDist", mob.distanceTo(enemy),
                    "enemy", owner == null ? null : owner.code(),
                    "focus", e.target == null ? null : e.target.toString().substring(0, 6));
        }
    }

    private static void observe(ServerLevel level, Encounter e, Encounter.Member m, Pillager mob, LivingEntity enemy, long now) {
        var previous = e.target;
        var earlier = e.command;
        e.engage(enemy.getUUID(), now);
        TacticalTrace.target(level, e, previous, earlier, "sight");
        if (m.sightAt < 0 || now < m.sightAt || now - m.sightAt > 20) {
            TacticalTrace.log(level, e, m, "SIGHT", "kind", e.targetKind, "targetDist", mob.distanceTo(enemy),
                    "weaponClass", weapon(enemy.getMainHandItem()), "pos", mob.position());
        }
        e.lastSeen = enemy.position();
        e.seenAt = now;
        e.clue = null;
        // Capture the actual eye at the confirmed sighting, not by resolving a live entity again later.
        if (e.arena && enemy.getUUID().equals(e.target)) {
            e.cover.remember(e.target, CoverCoordinator.point(enemy.getEyePosition()), now);
        }
        Vec3 center = enemy.getBoundingBox().getCenter();
        m.targetSpeed = m.sight == null || now <= m.sightAt ? 0 : center.distanceTo(m.sight) / (now - m.sightAt);
        m.sight = center;
        m.sightAt = now;
        m.visibility = visibility(level, enemy);
        WeaponObservation report = new WeaponObservation(enemy.getUUID(), weapon(enemy.getMainHandItem()), now, m.visibility);
        m.local.observe(report);
        Pillager captain = SquadManager.loaded(level, e, e.captain);
        if (captain != null && captain.isAlive()
                && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(mob))) e.reports.observe(report);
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
        if (counted && e.arena && !e.playerMode() && e.rival != null) {
            Vec3 delta = attacker.position().subtract(mob.position());
            int sector = ImpactBearing.sector(Math.atan2(delta.z, delta.x));
            boolean los = visible(level, e, mob, attacker, Math.min(RearAmbush.RANGE, FireControl.range(m.role, e.environment)));
            boolean seen = los && inView(mob.getViewVector(1F), attacker.getEyePosition().subtract(mob.getEyePosition()));
            m.defence.rear.hit(e.phase.rearBoard, attacker.getUUID(), impactClue(mob.getEyePosition(), sector, null, -1, now),
                    seen ? attacker.getEyePosition() : null, los && mob.distanceToSqr(attacker) <= 16 * 16, now);
        }
        if (!counted || !attacker.getUUID().equals(e.target)) return counted;
        if (inView(mob.getViewVector(1F), attacker.getEyePosition().subtract(mob.getEyePosition()))
                && visible(level, e, mob, attacker, 56)) observe(level, e, m, mob, attacker, now);
        else if (e.lastSeen == null || e.seenAt < 0 || e.seenAt > now || now - e.seenAt > 10) {
            // The victim learns a sector, not the hidden shooter's distance, height or coordinates.
            Vec3 diff = attacker.position().subtract(mob.position());
            int sector = ImpactBearing.sector(Math.atan2(diff.z, diff.x));
            e.clue = impactClue(mob.position(), sector, e.lastSeen, e.seenAt, now);
            e.lastSeen = null;
            e.seenAt = now;
        }
        return counted;
    }

    static Vec3 impactClue(Vec3 victim, int sector, Vec3 lastSeen, long seenAt, long now) {
        Vec3 old = lastSeen == null ? Vec3.ZERO : lastSeen.subtract(victim);
        long age = seenAt < 0 || seenAt > now ? -1 : now - seenAt;
        double angle = ImpactBearing.heading(sector, old.x, old.z, age);
        return victim.add(12 * Math.cos(angle), 0, 12 * Math.sin(angle));
    }

    private static WeaponCategory weapon(ItemStack stack) {
        if (!(stack.getItem() instanceof IGun gun)) return WeaponCategory.UNKNOWN;
        var id = gun.getGunId(stack);
        return classify(id == null ? null : id.toString());
    }

    static WeaponCategory classify(String gunId) {
        return WeaponCategory.valueOf(GunCatalog.classify(gunId).name());
    }

    static double visibility(ServerLevel level, LivingEntity enemy) {
        double visibility = enemy.isCrouching() ? 0.85 : 1;
        for (int dy = 0; dy <= 1; dy++) {
            var state = level.getBlockState(enemy.blockPosition().above(dy));
            if (state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN)
                    || state.is(Blocks.VINE) || state.is(BlockTags.CROPS) || state.is(BlockTags.LEAVES)) visibility -= 0.28;
        }
        return Math.max(0.35, visibility);
    }
}
