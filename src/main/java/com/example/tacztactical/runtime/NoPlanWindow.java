package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;

import java.util.Objects;
import java.util.UUID;

/** An arena planner's consecutive unsuccessful decisions, not a command or a fire receipt. */
final class NoPlanWindow {
    static final int RETRY = 5, GRACE = 3 * RETRY;
    private UUID captain, focus;
    private CommandState order;
    private boolean relief;
    private long since, lastDecision, lastTick = -1;

    // A new ORDER always takes the route back, including during delivery. A routine rotation
    // can subsequently fail to produce a firing position for its base guns (r42). Explicit
    // holds, pressure/defensive orders and movement duties never grant this exception.
    static boolean rotation(long now, CommandState order, Tempo tempo) {
        if (order == null || now > order.expiresTick()) return true;
        return now > order.deliveryTick() && order.canStart(now, true, true)
                && (tempo == Tempo.BROKEN_FIRE_MOVEMENT || tempo == Tempo.OPEN_DOCTRINE)
                && (order.type() == OrderType.SUPPRESS || order.type() == OrderType.OVERWATCH
                || order.type() == OrderType.FLANK);
    }

    /** Run once after the phase/prepare/recovery/open-line owners have had first refusal. */
    void tick(long now, UUID issuer, UUID target, CommandState current, Tempo tempo,
              boolean free, boolean refused) {
        track(now, issuer, target, current, free && rotation(now, current, tempo), refused, false);
    }

    // PRESSURE is not a routine rotation. Only the delivered bound (never its consolidation
    // beat) can be inherited by base guns after the entire maneuver element is incapacitated.
    void update(long now, UUID issuer, UUID target, CommandState current, Directive directive,
                boolean free, boolean refused, boolean disabledElement) {
        boolean bound = disabledElement && directive != null && directive.tempo() == Tempo.PRESSURE
                && directive.coordinated() && directive.advance() && directive.order() == OrderType.FLANK
                && current != null && current.type() == directive.order() && now > current.deliveryTick()
                && current.canStart(now, true, true) && "stalled_bound".equals(directive.reason());
        if (bound) track(now, issuer, target, current, free, refused, true);
        else tick(now, issuer, target, current, directive == null ? null : directive.tempo(), free, refused);
    }

    private void track(long now, UUID issuer, UUID target, CommandState current,
                       boolean enabled, boolean refused, boolean inherit) {
        if (!enabled || issuer == null || target == null) {
            captain = null;
            return;
        }
        if (lastTick != now - 1 || !issuer.equals(captain) || !target.equals(focus)
                || relief != inherit || !Objects.equals(current, order) || now - lastDecision > RETRY) {
            captain = null;
            if (!refused) return;
            captain = issuer;
            focus = target;
            order = current;
            relief = inherit;
            since = now;
        }
        lastTick = now;
        if (refused) lastDecision = now;
        else if (now - lastDecision >= RETRY) captain = null;
    }

    boolean allows(long now, UUID issuer, UUID target, CommandState current) {
        return matches(now, issuer, target, current) && now - since >= GRACE;
    }

    boolean relieving(long now, UUID issuer, UUID target, CommandState current) {
        return relief && matches(now, issuer, target, current) && lastDecision - since >= 2 * RETRY;
    }

    // Three actual refusals at t, t+5, t+10 suffice only with independent range evidence.
    // No extrapolation across a missed decision, changed order or a skipped recovery tick.
    boolean earlyTransfer(long now, UUID issuer, UUID target, CommandState current, double reportedDistance, int range) {
        return matches(now, issuer, target, current) && lastDecision - since >= 2 * RETRY
                && range > 0 && Double.isFinite(reportedDistance) && reportedDistance > range;
    }

    private boolean matches(long now, UUID issuer, UUID target, CommandState current) {
        return captain != null && lastTick == now && captain.equals(issuer)
                && focus.equals(target) && Objects.equals(order, current);
    }
}
