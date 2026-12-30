package com.example.tacztactical.integration.animation;

import java.util.Objects;

/** One server-side timeline per managed gunner. No world operations, timers or client imports. */
public final class GunnerAnimation {
    public enum Intent { IDLE, HIDDEN, PEEK, CONFIRM, BURST_END, CANCEL, HURT, COVER_LOST }
    public enum Phase { IDLE, AIM_BEHIND_COVER, PEEK_STAND, PEEK_PRONE, CONFIRM, FIRE, RECOIL, WITHDRAW, RELOAD }
    public enum Side { LEFT, CENTER, RIGHT }

    /** FIRE and RECOIL are sampled overlays, never persistent network phases. */
    public record Snapshot(Phase phase, long started, boolean prone, Side side, float initialExposure,
                           float initialAim, long shotTick, long shots, long sentAt) {
        private boolean usable(double now) {
            return phase != null && phase != Phase.FIRE && phase != Phase.RECOIL && side != null
                    && (phase != Phase.PEEK_PRONE || prone) && (phase != Phase.PEEK_STAND || !prone)
                    && started >= 0 && started <= sentAt && Double.isFinite(now)
                    && now >= sentAt - 2 && now <= sentAt + 30.0
                    && initialExposure >= 0 && initialExposure <= 1 && initialAim >= 0 && initialAim <= 1
                    && (shots == 0 ? shotTick == -1 : shots > 0 && shotTick >= 0 && shotTick <= sentAt);
        }
    }

    /** Weights in [0,1], except signed lean (-1 = entity's left, +1 = right). */
    public record Pose(Phase phase, boolean prone, float exposure, float lean, float aim, float recoil,
                       float reload, float crouch) {
        public static final Pose HOLD = new Pose(Phase.IDLE, false, 0, 0, 0, 0, 0, 0);
    }

    private static final int RETREAT_TICKS = 3;
    private static final int KICK_TICKS = 3;
    private Snapshot state = new Snapshot(Phase.IDLE, 0, false, Side.CENTER, 0, 0, -1, 0, 0);

    /** Call once per tick with authoritative posture and TaCZ reload status, not desired posture. */
    public Snapshot update(long tick, Intent intent, boolean prone, Side side, boolean reloading) {
        Objects.requireNonNull(intent);
        Objects.requireNonNull(side);
        if (tick < state.sentAt) return state;

        boolean abort = switch (intent) {
            case BURST_END, CANCEL, HURT, COVER_LOST -> true;
            default -> false;
        };
        // The brain must acknowledge being back in safety. Late confirm/shot cannot re-open a peek.
        boolean locked = state.phase == Phase.WITHDRAW && (tick - state.started < RETREAT_TICKS
                || (intent != Intent.HIDDEN && intent != Intent.IDLE));
        Phase next;
        if (abort || locked) {
            next = Phase.WITHDRAW;
            side = state.side;
        } else if (reloading) {
            next = Phase.RELOAD;
        } else {
            next = switch (intent) {
                case IDLE -> Phase.IDLE;
                case HIDDEN -> Phase.AIM_BEHIND_COVER;
                case PEEK -> prone ? Phase.PEEK_PRONE : Phase.PEEK_STAND;
                case CONFIRM -> Phase.CONFIRM;
                default -> throw new IllegalStateException("Unhandled intent: " + intent);
            };
        }
        boolean transition = next != state.phase;
        float start = transition ? exposure(state, tick) : state.initialExposure;
        float fromAim = transition ? aim(state, tick) : state.initialAim;
        state = new Snapshot(next, transition ? tick : state.started, prone, side, start, fromAim,
                state.shotTick, state.shots, tick);
        return state;
    }

    /** Feed exactly once per successful SERVER GunFirePostEvent. This never authorizes a shot. */
    public Snapshot shot(long tick) {
        if (tick >= state.sentAt) {
            state = new Snapshot(state.phase, state.started, state.prone, state.side, state.initialExposure,
                    state.initialAim, tick, state.shots + 1, tick);
        }
        return state;
    }

    /** Client-side pure sampling at estimated server gameTime + partial tick. */
    public static Pose sample(Snapshot s, double now) {
        if (s == null || !s.usable(now)) return Pose.HOLD;
        now = Math.max(now, s.sentAt);
        double age = now - s.started;
        float out = exposure(s, now);
        float lean = switch (s.side) {
            case LEFT -> -out;
            case RIGHT -> out;
            case CENTER -> 0;
        };
        float aim = aim(s, now);
        float reload = s.phase == Phase.RELOAD ? ease(age / 3) : 0;
        float crouch = s.phase == Phase.IDLE || s.prone ? 0 : 1 - out;
        Phase display = s.phase;
        float kick = 0;
        double sinceShot = now - s.shotTick;
        if (s.shots > 0 && sinceShot < KICK_TICKS && s.phase != Phase.RELOAD) {
            float remaining = (float) (1 - sinceShot / KICK_TICKS);
            kick = remaining * remaining * (s.prone ? 0.65f : 1);
            if (s.phase != Phase.WITHDRAW) display = sinceShot < 1 ? Phase.FIRE : Phase.RECOIL;
        }
        return new Pose(display, s.prone, out, out == 0 ? 0 : lean, aim, kick, reload, crouch);
    }

    private static float aim(Snapshot s, double now) {
        float target = switch (s.phase) {
            case IDLE, RELOAD -> 0;
            case AIM_BEHIND_COVER, WITHDRAW -> 0.72f;
            case PEEK_STAND, PEEK_PRONE -> 0.90f;
            case CONFIRM -> 1;
            default -> throw new IllegalStateException("Invalid base phase");
        };
        float blend = ease((now - s.started) / (s.phase == Phase.CONFIRM ? 2 : 3));
        return s.initialAim + (target - s.initialAim) * blend;
    }

    private static float exposure(Snapshot s, double now) {
        double age = now - s.started;
        return switch (s.phase) {
            case PEEK_STAND, PEEK_PRONE, CONFIRM -> {
                int ticks = s.phase == Phase.CONFIRM ? 2 : s.prone ? 6 : 4;
                yield s.initialExposure + (1 - s.initialExposure) * ease(age / ticks);
            }
            case WITHDRAW -> {
                float left = (float) Math.clamp(1 - age / RETREAT_TICKS, 0, 1);
                yield s.initialExposure * left * left;
            }
            default -> 0;
        };
    }

    private static float ease(double progress) {
        float t = (float) Math.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
