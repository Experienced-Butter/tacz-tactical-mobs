package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Event;
import com.example.tacztactical.core.cover.CoverTactics.Status;

import java.util.List;
import java.util.Objects;

/** Pure per-member controller. Call once per server tick and report successful fire before navigation. */
public final class PeekCycle {
    /** Runtime movement has acceleration and path alignment, so it uses a longer bounded exit. */
    public static final int RUNTIME_OUT_TICKS = 40;
    /** Let the real weapon settle after standing up at the firing point before judging a stall. */
    public static final int RUNTIME_STALL_TICKS = 24;
    public static final int PREPARE_TICKS = 8, OUT_TICKS = 20, STALL_TICKS = 5, RETURN_TICKS = 30;
    public static final Budget DEFAULT = new Budget(8, 3);

    private PeekCycle() {}

    public enum Phase { HIDDEN, PEEK_OUT, EXPOSED, WITHDRAW }
    public enum Action { HOLD, MOVE_OUT, FIRE, MOVE_BACK, REPLAN }
    public enum Signal {
        TICK, START, EXPOSED, CLEAR_SHOT, SHOT, BURST_SHOT, BURST_END,
        TARGET_LOST, SUPPRESSED, INJURED, COMPROMISED, CANCEL
    }
    public enum Reason {
        PREPARING, STARTED, MOVING, CONFIRM, READY, FIRED, BURST_END, TARGET_LOST, SUPPRESSED, INJURED,
        COMPROMISED, DANGER, CANCELLED, EARLY_EXPOSURE, LEFT_PEEK, TIMEOUT, STALLED, RETURNING, RETURN_TIMEOUT, RETURNED
    }

    /** A ceiling, not a promise to finish the weapon's usual burst. Never wait for a reload in the open. */
    public record Budget(int exposedTicks, int maxShots) {
        public Budget {
            if (exposedTicks < 2 || exposedTicks > 24 || maxShots < 1 || maxShots > 10) {
                throw new IllegalArgumentException("Expected 2..24 exposed ticks and 1..10 shots");
            }
        }

        public static Budget forRole(Role role, boolean suppressing) {
            return switch (role) {
                case SNIPER, BOUNTY_HUNTER, SHOTGUNNER -> new Budget(6, 1);
                case ASSAULTER -> new Budget(12, 5);
                case MACHINE_GUNNER -> new Budget(24, 10);
                case CAPTAIN, RIFLEMAN -> suppressing ? new Budget(20, 9) : DEFAULT;
            };
        }
    }

    /** A permit expires at the tick boundary; intermediate burst shots never extend either budget. */
    public record State(Phase phase, long sinceTick, long startTick, long permitTick, long lastShotTick,
                        Budget budget, int shots) {
        private State(Phase phase, long sinceTick, long startTick, Budget budget) {
            this(phase, sinceTick, startTick, -1, -1, budget, 0);
        }

        public State {
            Objects.requireNonNull(phase);
            Objects.requireNonNull(budget);
            if (startTick < 0 || sinceTick < startTick) throw new IllegalArgumentException("Invalid phase clock");
            if (shots < 0 || shots > budget.maxShots()) throw new IllegalArgumentException("Invalid shot count");
        }
    }

    public record Input(boolean atHide, boolean atPeek, boolean ready, boolean targetKnown,
                        boolean clearShot, boolean cancel, boolean danger, Status status) {
        public Input { Objects.requireNonNull(status); }
    }

    public record Step(State state, Action action, List<Event> events, Reason reason) {
        public Step { events = List.copyOf(events); }
    }

    public static State hidden(long now) { return hidden(now, DEFAULT); }
    public static State hidden(long now, Budget budget) { return new State(Phase.HIDDEN, now, now, budget); }

    public static Step tick(State state, long now, Input input) {
        return event(state, now, input, Signal.TICK);
    }

    public static Step tick(State state, long now, Input input, int exitTicks) {
        return event(state, now, input, Signal.TICK, exitTicks, STALL_TICKS);
    }

    public static Step tick(State state, long now, Input input, int exitTicks, int stallTicks) {
        return event(state, now, input, Signal.TICK, exitTicks, stallTicks);
    }

    public static Step event(State s, long now, Input in, Signal signal) {
        return event(s, now, in, signal, OUT_TICKS, STALL_TICKS);
    }

    /** Legacy bounded exit; keeps the original stall horizon for the pure state-machine callers. */
    public static Step event(State s, long now, Input in, Signal signal, int exitTicks) {
        return event(s, now, in, signal, exitTicks, STALL_TICKS);
    }

    /** Same exposure/trigger budgets, with explicit physical exit and weapon-settling allowances. */
    public static Step event(State s, long now, Input in, Signal signal, int exitTicks, int stallTicks) {
        Objects.requireNonNull(signal);
        if (exitTicks < 1 || exitTicks > 80) throw new IllegalArgumentException("Expected a bounded exit window of 1..80 ticks");
        if (stallTicks < 1 || stallTicks > 40) throw new IllegalArgumentException("Expected a bounded stall window of 1..40 ticks");
        if (now < s.sinceTick() || now < s.lastShotTick() || now < s.permitTick()) {
            throw new IllegalArgumentException("Time moved backwards");
        }
        long age = now - s.sinceTick();
        if (in.status() != Status.SAFE || signal == Signal.COMPROMISED) {
            return retreat(s, now, Reason.COMPROMISED, Action.REPLAN, Event.COVER_COMPROMISED);
        }
        if (in.danger()) return retreat(s, now, Reason.DANGER, Action.REPLAN);
        if (s.phase() == Phase.WITHDRAW) {
            if (in.atHide()) return step(hidden(now, s.budget()), Action.HOLD, Reason.RETURNED, Event.PEEK_CYCLE_DONE);
            if (age >= RETURN_TICKS) return step(s, Action.REPLAN, Reason.RETURN_TIMEOUT);
            return step(s, Action.MOVE_BACK, Reason.RETURNING);
        }
        Reason stop = switch (signal) {
            case CANCEL -> Reason.CANCELLED;
            case TARGET_LOST -> Reason.TARGET_LOST;
            case INJURED -> Reason.INJURED;
            case SUPPRESSED -> Reason.SUPPRESSED;
            case BURST_END -> Reason.BURST_END;
            default -> in.cancel() ? Reason.CANCELLED : !in.targetKnown() ? Reason.TARGET_LOST : null;
        };
        if (stop != null) {
            if (s.phase() == Phase.HIDDEN && in.atHide()) return step(hidden(now, s.budget()), Action.HOLD, stop);
            return retreat(s, now, stop, Action.MOVE_BACK);
        }
        if (signal == Signal.SHOT || signal == Signal.BURST_SHOT) return shot(s, now, signal == Signal.SHOT);
        if (s.phase() == Phase.HIDDEN) {
            if (!in.atHide()) return retreat(s, now, Reason.RETURNING, Action.MOVE_BACK);
            if (age < PREPARE_TICKS || !in.ready() || (signal != Signal.TICK && signal != Signal.START)) {
                return step(s, Action.HOLD, Reason.PREPARING);
            }
            return step(new State(Phase.PEEK_OUT, now, now, s.budget()), Action.MOVE_OUT, Reason.STARTED, Event.PEEK_START);
        }
        if (now - s.startTick() >= exitTicks + s.budget().exposedTicks()
                || age >= (s.phase() == Phase.PEEK_OUT ? exitTicks : s.budget().exposedTicks())) {
            return retreat(s, now, Reason.TIMEOUT, Action.MOVE_BACK);
        }
        if (s.phase() == Phase.PEEK_OUT) {
            if (in.atPeek()) {
                return step(new State(Phase.EXPOSED, now, s.startTick(), s.budget()), Action.HOLD, Reason.CONFIRM, Event.PEEK_EXPOSE);
            }
            if (signal == Signal.EXPOSED) return retreat(s, now, Reason.EARLY_EXPOSURE, Action.MOVE_BACK);
            return step(s, Action.MOVE_OUT, Reason.MOVING);
        }
        if (!in.atPeek()) return retreat(s, now, Reason.LEFT_PEEK, Action.MOVE_BACK);
        if (now - Math.max(s.sinceTick(), s.lastShotTick()) >= stallTicks) {
            return retreat(s, now, Reason.STALLED, Action.MOVE_BACK);
        }
        boolean fire = age > 0 && in.ready() && in.clearShot() && s.lastShotTick() != now
                && (signal == Signal.TICK || signal == Signal.CLEAR_SHOT);
        var next = new State(Phase.EXPOSED, s.sinceTick(), s.startTick(), fire ? now : -1, s.lastShotTick(), s.budget(), s.shots());
        return fire ? step(next, Action.FIRE, Reason.READY) : step(next, Action.HOLD, Reason.CONFIRM);
    }

    public static Step shot(State s, long now) { return shot(s, now, true); }

    /** Use the exact state returned with FIRE. Never acknowledge a failed TaCZ operation. */
    public static Step shot(State s, long now, boolean burstFinished) {
        if (s.phase() != Phase.EXPOSED || now <= s.sinceTick() || s.permitTick() != now || s.lastShotTick() == now) {
            throw new IllegalStateException("No outstanding fire permit at tick " + now);
        }
        State fired = new State(Phase.EXPOSED, s.sinceTick(), s.startTick(), -1, now, s.budget(), s.shots() + 1);
        if (burstFinished || fired.shots() >= s.budget().maxShots()) {
            return retreat(fired, now, Reason.FIRED, Action.MOVE_BACK, Event.PEEK_FIRE);
        }
        return step(fired, Action.HOLD, Reason.FIRED, Event.PEEK_FIRE);
    }

    private static Step retreat(State s, long now, Reason reason, Action action, Event... prior) {
        if (s.phase() == Phase.WITHDRAW) return step(s, action, reason, prior);
        List<Event> events = prior.length == 0 ? List.of(Event.PEEK_RETREAT) : List.of(prior[0], Event.PEEK_RETREAT);
        State back = new State(Phase.WITHDRAW, now, s.startTick(), -1, s.lastShotTick(), s.budget(), s.shots());
        return new Step(back, action, events, reason);
    }

    private static Step step(State s, Action action, Reason reason, Event... events) {
        return new Step(s, action, List.of(events), reason);
    }
}
