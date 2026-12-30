package com.example.tacztactical.runtime;

import com.example.tacztactical.core.AdvancePolicy;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics.Purpose;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Server-thread advance permit allocator. Only an explicit coordinated advancing order can
 * issue up to max(1, floor(alive/4)) short leases. Everyone else stays on fire/cover duty.
 */
final class AdvanceCoordinator {
    /** A mover must reach a forward hide or yield the slot after at most 2.4 seconds. */
    static final int LEASE_TICKS = 48;
    private static final int ACTIVE_PEEK_CAP_TICKS = 100;
    private final Set<UUID> movers = new LinkedHashSet<>();
    private boolean advancing;
    private boolean announced;

    void reset(Encounter e) {
        movers.clear();
        advancing = false;
        announced = false;
        for (var m : e.members.values()) {
            m.advancePermit = !e.arena;
            m.advanceBoundStarted = false;
            m.advanceLease = 0;
        }
    }

    private static boolean inForwardPeek(Encounter.Member m) {
        return m.peek != null && m.peek.assignment.member().purpose() != Purpose.STATION;
    }

    void tick(ServerLevel level, Encounter e, long now) {
        if (!e.arena) {
            for (var m : e.members.values()) m.advancePermit = true;
            return;
        }
        Directive directive = e.directiveFor(now, true);
        boolean orderAdvancing = directive != null && directive.advance()
                && e.lastSeen != null && !e.withdrawing() && !e.reactingToFirstContact(now);
        if (!orderAdvancing) {
            for (var it = movers.iterator(); it.hasNext(); ) {
                var m = e.members.get(it.next());
                if (m == null || !inForwardPeek(m)) it.remove();
            }
        }
        // Keep already-launched cover bounds safe, but let ordinary movers yield at lease expiry.
        for (var it = movers.iterator(); it.hasNext(); ) {
            UUID id = it.next();
            var m = e.members.get(id);
            Pillager p = m == null ? null : SquadManager.loaded(level, e, id);
            if (m == null || p == null || !p.isAlive()) {
                it.remove();
                continue;
            }
            boolean peek = inForwardPeek(m);
            if (peek) m.advanceBoundStarted = true;
            if (!orderAdvancing && !peek || now >= m.advanceLease && !peek
                    || m.advanceBoundStarted && m.peek == null || peek && now - m.advanceLease > ACTIVE_PEEK_CAP_TICKS) {
                it.remove();
                release(level, e, m, now, peek && now - m.advanceLease > ACTIVE_PEEK_CAP_TICKS ? "peek_cap" : !orderAdvancing ? "order_changed" : "lease_done");
            }
        }
        int alive = e.members.size();
        int quota = AdvancePolicy.moverQuota(alive);
        long quiet = e.mutualQuietTicks(now);
        if (orderAdvancing && movers.size() < quota) {
            var candidates = new ArrayList<Encounter.Member>();
            for (var m : e.members.values()) {
                if (movers.contains(m.id) || m.peek != null || m.advanceLease > now) continue;
                Pillager p = SquadManager.loaded(level, e, m.id);
                if (p == null || !p.isAlive() || SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) continue;
                double distance = Math.sqrt(p.position().distanceToSqr(e.lastSeen));
                int range = FireControl.range(m.role, e.environment);
                if (AdvancePolicy.mayBoundForward(distance, range, quiet)) candidates.add(m);
            }
            candidates.sort(Comparator.comparingLong((Encounter.Member m) -> m.lastAdvanceAt)
                    .thenComparingInt(m -> m.slot));
            for (var m : candidates) {
                if (movers.size() >= quota) break;
                Pillager p = SquadManager.loaded(level, e, m.id);
                movers.add(m.id);
                m.advanceLease = now + LEASE_TICKS;
                m.advanceBoundStarted = false;
                m.lastAdvanceAt = now;
                double distance = Math.sqrt(p.position().distanceToSqr(e.lastSeen));
                TacticalTrace.log(level, e, m, "ADVANCE_LEAD", "quota", quota, "alive", alive,
                        "distance", distance,
                        "weaponRange", FireControl.range(m.role, e.environment), "quietTicks", quiet,
                        "leaseUntil", m.advanceLease, "order", directive.order());
            }
        }
        for (var m : e.members.values()) m.advancePermit = !e.arena || movers.contains(m.id);
        if (advancing != orderAdvancing || announced != orderAdvancing) {
            advancing = orderAdvancing;
            announced = orderAdvancing;
            TacticalTrace.log(level, e, null, "ADVANCE_STATE", "state", advancing ? "ADVANCING" : "COVER_FIRE",
                    "quota", quota, "movers", movers.size(), "quietTicks", quiet, "alive", alive);
        }
    }

    private static void release(ServerLevel level, Encounter e, Encounter.Member m, long now, String reason) {
        TacticalTrace.log(level, e, m, "ADVANCE_RELEASE", "reason", reason, "leaseRemaining", m.advanceLease - now);
    }
}
