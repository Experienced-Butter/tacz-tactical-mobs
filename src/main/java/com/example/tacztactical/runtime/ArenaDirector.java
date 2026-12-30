package com.example.tacztactical.runtime;

import com.example.tacztactical.config.TacticalConfig;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.arena.ArenaOutcome;
import com.example.tacztactical.core.arena.ArenaRules;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** One transient match per overworld manager; no entity or level references survive a tick. */
final class ArenaDirector {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TicketType<UUID> TICKET = TicketType.create("tacztactical_arena", UUID::compareTo);
    private static final int RADIUS = 4;
    private record Match(Encounter red, Encounter blue, ChunkPos center, long start) {}
    private record Formation(List<Vec3> red, List<Vec3> blue) {}
    private record Strength(int alive, double health) {}
    private Match match;
    private boolean fighting;
    private String lastResult;
    final Set<UUID> projectiles = new HashSet<>();

    boolean active() { return match != null; }
    boolean fighting() { return fighting; }
    String lastResult() { return lastResult; }

    /** Null on success. Both sites are checked before committing either roster. */
    String start(ServerLevel level, SquadManager manager, Vec3 center, TacticalDoctrine redDoctrine,
                 TacticalDoctrine blueDoctrine, int players, int requested) {
        if (active()) return "已有竞技场对局，请先使用 arena stop。";
        if (level.dimension() != Level.OVERWORLD || level.getDifficulty() == Difficulty.PEACEFUL
                || SquadManager.limit() == 0) return "竞技场需要非和平主世界，并启用战术 AI。";
        var random = new Random(level.random.nextLong());
        var redRoles = SquadDeployment.roles(redDoctrine, players, requested, null, random);
        var blueRoles = SquadDeployment.roles(blueDoctrine, players, requested, null, random);
        Formation site = formation(level, center, redRoles.size());
        if (site == null) return "没有足够的安全对射位置，请选择已加载且开阔的地表。";
        var first = SquadDeployment.deploy(level, manager, redRoles, site.red, redDoctrine, center, ChatFormatting.RED);
        if (first.squad() == null) return first.error();
        Encounter red = first.squad(), blue = null;
        try {
            var second = SquadDeployment.deploy(level, manager, blueRoles, site.blue, blueDoctrine, center, ChatFormatting.BLUE);
            blue = second.squad();
            if (blue == null) return second.error();
            red.rival = blue.id;
            blue.rival = red.id;
            ChunkPos chunk = new ChunkPos(BlockPos.containing(center));
            long start = level.getGameTime() + TacticalConfig.ARENA_COUNTDOWN_TICKS.get();
            level.getChunkSource().addRegionTicket(TICKET, chunk, RADIUS, red.id);
            match = new Match(red, blue, chunk, start);
            TacticalTrace.log(level, null, null, "ARENA_START", "center", center,
                    "redId", red.code(), "redFaction", red.faction, "redDoctrine", redDoctrine.id(), "redRoles", redRoles,
                    "blueId", blue.code(), "blueFaction", blue.faction, "blueDoctrine", blueDoctrine.id(), "blueRoles", blueRoles);
            TacticalTrace.log(level, null, null, "ARENA_COUNTDOWN_START", "redId", red.code(), "blueId", blue.code(), "fightAt", start);
            return null;
        } finally {
            if (match == null) {
                manager.retire(level, red);
                if (blue != null) manager.retire(level, blue);
            }
        }
    }

    private static Formation formation(ServerLevel level, Vec3 center, int size) {
        for (Vec3 axis : List.of(new Vec3(1, 0, 0), new Vec3(0, 0, 1))) {
            Vec3 lateral = new Vec3(axis.z, 0, axis.x);
            for (int depth : new int[]{18, 16, 20}) {
                var red = new ArrayList<Vec3>();
                var blue = new ArrayList<Vec3>();
                for (int offset : new int[]{0, -3, 3, -6, 6, -9, 9, -12, 12}) {
                    Vec3 lane = center.add(lateral.scale(offset));
                    Vec3 a = SquadDeployment.safeSpot(level, lane.add(axis.scale(-depth)));
                    Vec3 b = SquadDeployment.safeSpot(level, lane.add(axis.scale(depth)));
                    if (a == null || b == null || Math.abs(a.y - b.y) > 4
                            || !red.isEmpty() && (Math.abs(a.y - red.getFirst().y) > 3 || Math.abs(b.y - blue.getFirst().y) > 3)
                            || level.players().stream().anyMatch(p -> p.distanceToSqr(a) < 100 || p.distanceToSqr(b) < 100)
                            || !SquadDeployment.clearLane(level, a, b)) continue;
                    red.add(a);
                    blue.add(b);
                    if (red.size() == size) return new Formation(red, blue);
                }
            }
        }
        return null;
    }

    void tick(ServerLevel level, SquadManager manager, long now) {
        if (!active()) return;
        if (SquadManager.limit() == 0 || level.getDifficulty() == Difficulty.PEACEFUL) {
            stop(level, manager);
            return;
        }
        level.resetEmptyTime(); // A console-only match must keep ticking the entities, not just the clock.
        if (now < match.start) return;
        if (!fighting) {
            fighting = true;
            TacticalTrace.log(level, null, null, "ARENA_FIGHT", "redId", match.red.code(), "blueId", match.blue.code(),
                    "maxTicks", TacticalConfig.ARENA_MAX_MATCH_TICKS.get());
            CombatTarget.refresh(level, match.red, now);
            CombatTarget.refresh(level, match.blue, now);
        }
        evaluate(level, manager, now);
    }

    void finishWithdrawal(ServerLevel level, SquadManager manager, long now) {
        // Both brains must have run before either squad's successful retreat can decide the match.
        if (fighting && (out(match.red) || out(match.blue))) evaluate(level, manager, now);
    }

    private static boolean out(Encounter e) {
        return e.withdrawn || e.state == CombatState.ENDED || e.state == CombatState.DEAD || e.members.isEmpty();
    }

    private static Strength strength(ServerLevel level, Encounter team) {
        int alive = 0;
        double health = 0;
        for (UUID id : team.members.keySet()) {
            if (level.getEntity(id) instanceof Pillager mob && mob.isAlive() && !mob.isRemoved()
                    && mob.getPersistentData().hasUUID(SquadManager.MARKER)
                    && team.id.equals(mob.getPersistentData().getUUID(SquadManager.MARKER))) {
                alive++;
                health += mob.getHealth();
            }
        }
        return new Strength(alive, health);
    }

    private ArenaRules.Snapshot snapshot(ServerLevel level, long now) {
        var red = strength(level, match.red);
        var blue = strength(level, match.blue);
        return new ArenaRules.Snapshot(red.alive, red.health, blue.alive, blue.health,
                out(match.red), out(match.blue), Math.max(0, now - match.start), TacticalConfig.ARENA_MAX_MATCH_TICKS.get());
    }

    private void evaluate(ServerLevel level, SquadManager manager, long now) {
        var snapshot = snapshot(level, now);
        ArenaOutcome outcome = ArenaRules.evaluate(snapshot);
        if (!ArenaRules.finished(outcome)) return;
        String fields = report(match.red, match.blue, snapshot, outcome);
        lastResult = "ARENA_RESULT " + fields;
        TacticalTrace.result(level, fields);
        LOGGER.info("{}", lastResult);
        stop(level, manager);
    }

    String status(ServerLevel level) {
        if (!active()) return "arena=idle";
        long now = level.getGameTime();
        return (fighting ? "arena=fighting " : "arena=countdown remaining=" + Math.max(0, match.start - now) + " ")
                + report(match.red, match.blue, snapshot(level, now), ArenaOutcome.ONGOING);
    }

    static String report(Encounter red, Encounter blue, ArenaRules.Snapshot s, ArenaOutcome outcome) {
        return String.format(Locale.ROOT, "redDoctrine=%s blueDoctrine=%s winner=%s ticks=%d redAlive=%d blueAlive=%d "
                        + "redHealth=%.2f blueHealth=%.2f redShots=%d blueShots=%d redHits=%d blueHits=%d "
                        + "redReloads=%d blueReloads=%d redWithdrawn=%s blueWithdrawn=%s redId=%s blueId=%s",
                red.doctrine.id(), blue.doctrine.id(), outcome, s.elapsedTicks(), s.redAlive(), s.blueAlive(),
                s.redHealth(), s.blueHealth(), red.shots(), blue.shots(), red.confirmedHits, blue.confirmedHits,
                red.reloads(), blue.reloads(), red.withdrawn, blue.withdrawn, red.code(), blue.code());
    }

    boolean stop(ServerLevel level, SquadManager manager) {
        if (!active()) return false;
        Match old = match;
        TacticalTrace.log(level, null, null, "ARENA_STOP", "redId", old.red.code(), "blueId", old.blue.code(),
                "fighting", fighting, "projectiles", projectiles.size());
        match = null;
        fighting = false;
        try {
            manager.retire(level, old.red);
            manager.retire(level, old.blue);
            for (UUID id : Set.copyOf(projectiles)) {
                if (level.getEntity(id) instanceof Projectile p && p.getPersistentData().getBoolean(TacticalEvents.ARENA)) p.discard();
            }
        } finally {
            projectiles.clear();
            level.getChunkSource().removeRegionTicket(TICKET, old.center, RADIUS, old.red.id);
        }
        return true;
    }
}
