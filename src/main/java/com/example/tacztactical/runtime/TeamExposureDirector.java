package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle.Phase;
import com.example.tacztactical.core.team.ExposureWindowEvidence;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.HOLD_FIRE;
import static com.example.tacztactical.core.cover.CoverTactics.Stance.STANDING;

/** One optional station sortie. Only the phase executor drives motion and consumes trigger results. */
final class TeamExposureDirector {
    enum Intent { SUPPRESSIVE_ENTRY, SUPPRESSIVE_BURST, AIMED_FIRE, SUPPRESSIVE_CONTINUE }

    record Observation(UUID target, Vec3 point, long tick) {
        boolean fresh(UUID focus, long now, int age) {
            return target != null && target.equals(focus) && point != null && tick >= 0 && tick <= now && now - tick <= age;
        }
    }

    enum Source { SELF_BODY, TEAM_AREA }
    record Entry(Source source, UUID reporter, Observation sample) {
        Observation pointFor(Burst burst) {
            if (source == Source.TEAM_AREA) return burst.shots == 0 ? sample : burst.lastVisible;
            return burst.lastVisible == null ? sample : burst.lastVisible;
        }
    }

    /** Freeze one original, linked visual sample. Do not copy a teammate's sight into personal memory. */
    static Entry entry(UUID id, UUID focus, Set<UUID> linked, Map<UUID, Observation> personal, long now) {
        if (!linked.contains(id)) return null;
        var own = personal.get(id);
        if (own != null && own.fresh(focus, now, 12)) return new Entry(Source.SELF_BODY, id, own);
        Entry best = null;
        for (var observer : linked) {
            var sample = personal.get(observer);
            if (observer.equals(id) || sample == null || !sample.fresh(focus, now, 12)) continue;
            if (best == null || best.sample().tick() < sample.tick()) best = new Entry(Source.TEAM_AREA, observer, sample);
        }
        return best;
    }

    /** No reset on a missed shot, a squad report or a blind tick. */
    static final class Burst {
        int shots, continued;
        long lastShot = -1;
        Observation lastVisible;

        void seen(Observation observation) {
            lastVisible = observation;
            continued = 0;
        }

        boolean canContinue(UUID focus, long now) {
            return shots > 0 && continued < 2 && lastVisible != null && lastVisible.fresh(focus, now, 6);
        }

        Intent intent(boolean visible, boolean settled, UUID focus, long now) {
            if (shots == 0) return Intent.SUPPRESSIVE_ENTRY;
            if (!visible) return canContinue(focus, now) ? Intent.SUPPRESSIVE_CONTINUE : null;
            return settled ? Intent.AIMED_FIRE : Intent.SUPPRESSIVE_BURST;
        }

        boolean record(Intent intent, FireControl.Outcome result, long now) {
            if (!TeamPhaseDirector.fired(result) || now <= lastShot) return false;
            shots++;
            lastShot = now;
            if (intent == Intent.SUPPRESSIVE_CONTINUE) continued++;
            return true;
        }

        boolean expired(long exposed, long now) {
            return shots >= 6 || now - exposed >= 18 || shots > 0 && now - lastShot > 6;
        }
    }

    final UUID id;
    private final UUID focus;
    private final Candidate cover;
    private final Peek window;
    private final long issued, until, granted;
    private final Entry origin;
    private final Observation entry;
    private final Burst burst = new Burst();
    private Phase phase = Phase.HIDDEN;
    private long exposed = -1, back = -1;
    // Trace only. Never used for steering, authorizing a shot or extending a lease.
    private Vec3 departure, previousStep;
    private long previousStepAt = -1;
    private List<Point> departureThreats;

    private TeamExposureDirector(UUID id, TeamPhasePlan plan, Candidate cover, Peek window, Entry origin, long now) {
        this.id = id;
        this.origin = origin;
        this.granted = now;
        this.focus = origin.sample().target();
        this.cover = cover;
        this.window = window;
        this.entry = origin.sample();
        issued = plan.issuedAt();
        until = issued + plan.leaseTicks();
    }

    Phase phase() { return phase; }
    Side side() { return phase == Phase.PEEK_OUT || phase == Phase.EXPOSED ? window.side() : null; }

    static boolean eligible(TeamPhasePlan plan, TeamSnapshot.Member member) {
        var a = plan.assignments().get(member.id());
        return plan.phase() == HOLD_FIRE && a != null && a.duty() == OVERWATCH && member.hardCover()
                && member.gun().live() && member.gun().rounds() >= 6 && !member.contact().recentlyHit()
                && member.contact().distance() > PeekController.CLOSE_COVER_BREAK
                && FireControl.burstLimit(member.role(), true, 6) >= 2;
    }

    /** Only called after eligible rejected a member of a covered HOLD draft; NOT an offer. */
    static void traceSkipped(ServerLevel level, Encounter e, TeamPhasePlan draft, TeamSnapshot.Member member) {
        var a = draft.assignments().get(member.id());
        var why = new StringJoiner("|").setEmptyValue("UNKNOWN");
        if (a == null || a.duty() != OVERWATCH) why.add("NOT_OVERWATCH");
        if (!member.hardCover()) why.add("NO_HARD_COVER");
        if (!member.gun().live()) why.add("NOT_LIVE");
        if (member.gun().rounds() < 6) why.add("LOW_AMMO");
        if (member.contact().recentlyHit()) why.add("INJURED");
        if (member.contact().distance() <= PeekController.CLOSE_COVER_BREAK) why.add("TOO_CLOSE");
        if (FireControl.burstLimit(member.role(), true, 6) < 2) why.add("BURST_LIMIT");
        TacticalTrace.log(level, e, e.members.get(UUID.fromString(member.id())), "TEAM_EXPOSURE_SKIPPED",
                "plan", draft.issuedAt(), "offered", false, "reasons", why);
    }

    private static TeamExposureDirector rejected(ServerLevel level, Encounter e, Encounter.Member m,
            TeamPhasePlan draft, long now, Observation own, String reasons) {
        TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_OFFER_REJECTED", "plan", draft.issuedAt(),
                "offered", true, "reasons", reasons, "ownAge", own == null ? -1 : P0Diagnostics.age(now, own.tick()));
        return null;
    }

    static TeamPhasePlan publish(TeamPhasePlan draft, String member) {
        var old = draft.assignments().get(member);
        if (draft.phase() != HOLD_FIRE || old == null || old.duty() != OVERWATCH) return draft;
        var orders = new HashMap<>(draft.assignments());
        orders.put(member, new TeamPhasePlan.Assignment(SUPPRESS, TeamPhasePlan.Profile.STATIONARY,
                Optional.empty(), old.sector(), 6));
        return new TeamPhasePlan(draft.phase(), draft.issuedAt(), draft.leaseTicks(), draft.minimumFire(), orders);
    }

    static boolean singleStep(Foot hide, Peek peek) {
        var out = peek.feet();
        return peek.stance() == STANDING && hide.y() == out.y()
                && Math.abs(hide.x() - out.x()) + Math.abs(hide.z() - out.z()) == 1;
    }

    /** Single cardinal step from an arrived hide. The exit cell starts half a block from
     * its centre, but the actor still needs cover until arrival. Veto only: two samples
     * on the intended line cannot guarantee protection on the actual tick-by-tick walk. */
    static PeekController.Protection approachCheck(Field field, Vec3 start, Foot exit, List<Point> threats) {
        var end = CoverField.center(exit);
        var delta = start.subtract(end);
        double longitudinal = Math.max(Math.abs(delta.x), Math.abs(delta.z));
        if (!(longitudinal > .5)) throw new IllegalArgumentException("expected adjacent hide");
        var edge = end.add(delta.scale(.5 / longitudinal));
        var check = PeekController.protectionCheck(field, edge, STANDING, threats);
        if (check != PeekController.Protection.COVERED) return check;
        double middle = (.5 + PeekController.ARRIVAL_RADIUS) / 2;
        return PeekController.protectionCheck(field, end.add(delta.scale(middle / longitudinal)), STANDING, threats);
    }

    // Only supported area fire may bridge the last few blocks. Never extend aimed, short-gun
    // or ordinary cover/advance ranges, or manufacture a new sighting at this distance.
    static double areaRange(com.example.tacztactical.core.Role role, int direct) {
        return switch (role) {
            case CAPTAIN, RIFLEMAN, MACHINE_GUNNER -> Math.min(64, direct + 12);
            default -> direct;
        };
    }

    /** An open approach is legal only where the actor can already stop and fire on the primary.
     * Check both samples, rejecting unknown rays, other threats, and blocked friendly lanes. */
    static boolean shoulderApproach(Field field, Vec3 start, Foot hide, Peek peek, List<Point> threats,
                                    double range, java.util.function.Predicate<Vec3> clear) {
        if (!singleStep(hide, peek) || !field.walkable(hide) || !field.walkable(peek.feet()) || !PeekController.arrived(start, hide)
                || !PeekController.protectedAt(field, start, STANDING, threats)) return false;
        Vec3 out = CoverField.center(peek.feet());
        Vec3 delta = start.subtract(out);
        double longitudinal = Math.max(Math.abs(delta.x), Math.abs(delta.z));
        for (double distance : new double[]{.5, (.5 + PeekController.ARRIVAL_RADIUS) / 2}) {
            Vec3 sample = out.add(delta.scale(distance / longitudinal));
            var check = PeekController.protectionCheck(field, sample, STANDING, threats);
            if (check == PeekController.Protection.COVERED) continue;
            if (check != PeekController.Protection.HEAD_CLEAR
                    || PeekController.shoulder(field, sample, hide, peek, threats, range) != PeekController.FiringPoint.PASS
                    || !clear.test(sample)) return false;
        }
        return true;
    }

    // An already failed initial check. Only reread cheap predicates, never the protection geometry.
    private static String initialReasons(Encounter e, Encounter.Member m, Pillager p, Foot hide, Observation own, long now) {
        var why = new StringJoiner("|").setEmptyValue("NOT_PROTECTED");
        if (own == null) why.add("NO_FRESH_SELF");
        else if (!own.fresh(e.target, now, 12)) why.add("STALE_OR_OTHER_FOCUS");
        if (TeamPhaseDirector.pinned(m, now)) why.add("PINNED");
        if (m.peek != null) why.add("PEEK_BUSY");
        if (m.needsDraw) why.add("DRAW");
        if (m.reloadStarted >= 0) why.add("RELOAD");
        if (now < m.coverAfter) why.add("COVER_COOLDOWN");
        if (m.prone) why.add("PRONE");
        if (p.isSprinting()) why.add("SPRINT");
        if (!PeekController.settled(p.getNavigation().isDone(), p.getDeltaMovement())) why.add("UNSETTLED");
        if (!PeekController.arrived(p.position(), hide)) why.add("OFF_CENTER");
        return why.toString();
    }

    static TeamExposureDirector offer(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
            TerrainMap map, CoverField field, TeamPhasePlan draft, Entry source, long now) {
        var own = source == null ? null : source.sample();
        var hide = new Foot(p.getBlockX(), p.getBlockY(), p.getBlockZ());
        if (own == null || !own.fresh(e.target, now, 12) || TeamPhaseDirector.pinned(m, now)
                || now < m.hurtUntil || !TeamPhaseDirector.fit(p) || m.wounded.active()
                || m.peek != null || m.needsDraw || m.reloadStarted >= 0 || now < m.coverAfter || m.prone
                || p.isSprinting() || !PeekController.settled(p.getNavigation().isDone(), p.getDeltaMovement())
                || !PeekController.arrived(p.position(), hide) || !PeekController.protectedAt(field, p.position(), STANDING, e.cover.threats)) {
            if (!TacticalTrace.enabled()) return null;
            return rejected(level, e, m, draft, now, own, initialReasons(e, m, p, hide, own, now));
        }
        var assessment = CoverTactics.assess(field, hide, e.cover.threats);
        var face = assessment.face().orElse(null);
        if (face == null) return rejected(level, e, m, draft, now, own, "NO_FACE");
        int x = hide.x() + face.dx() - map.originX(), z = hide.z() + face.dz() - map.originZ();
        if (!map.inside(x, z)) return rejected(level, e, m, draft, now, own, "OUTSIDE_MAP");
        int root = e.cover.segments(map)[map.index(x, z)];
        if (root < 0) return rejected(level, e, m, draft, now, own, "NO_SEGMENT");
        // Same segmented obstacle key as CoverField.candidates; never reserve a synthetic second member.
        var key = (map.originX() + root % map.width()) + ":" + (map.originZ() + root / map.width());
        if (now < m.avoidUntil && key.equals(m.avoidCover)) return rejected(level, e, m, draft, now, own, "AVOID_COVER");
        var windows = CoverTactics.peeks(field, hide, e.cover.threats, m.role, false);
        if (windows.isEmpty()) {
            if (TacticalTrace.enabled()) {
                // Observe the same primary as peeks(), not necessarily the entry sample or live target.
                var primary = e.cover.threats.getFirst(); // a face requires a nonempty threat list
                var left = ExposureWindowEvidence.inspect(field, hide, assessment, Side.LEFT, primary);
                var right = ExposureWindowEvidence.inspect(field, hide, assessment, Side.RIGHT, primary);
                TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_WINDOW", "plan", draft.issuedAt(),
                        "age", now - draft.issuedAt(), "source", source.source(), "sampleAge", now - own.tick(),
                        "hide", hide, "face", face, "hideStatus", assessment.status(),
                        "threats", e.cover.threats.size(), "primary", primary,
                        "left", left.finding(), "right", right.finding(), "coverKey", key,
                        "leftBlocker", left.blocker(), "rightBlocker", right.blocker());
            }
            return rejected(level, e, m, draft, now, own, "NO_PEEK");
        }
        var failed = new LinkedHashSet<String>();
        for (var peek : windows) {
            if (!singleStep(hide, peek)) { failed.add("NOT_SINGLE_STEP"); continue; }
            var candidate = new TeamExposureDirector(m.id, draft, new Candidate(key, hide), peek, source, now);
            if (!candidate.windowOpen(level, e, field, p, m, now, failed)) continue;
            double range = areaRange(m.role, FireControl.range(m.role, e.environment));
            if (!shoulderApproach(field, p.position(), hide, peek,
                    e.cover.threats, range, sample -> {
                        Vec3 eye = sample.add(0, p.getEyeHeight(), 0);
                        return eye.distanceTo(own.point()) <= range && FireControl.laneFrom(level, e, p, eye, own.point());
                    })) {
                failed.add("APPROACH_" + peek.side() + "_UNSAFE");
                continue;
            }
            if (!CoverCoordinator.reserve(level, e, m, key, hide, now)) { failed.add("RESERVATION"); continue; }
            TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_OFFER_ACCEPTED", "plan", draft.issuedAt(),
                    "offered", true, "source", source.source(), "reporter", source.reporter(),
                    "sampleAge", now - own.tick(), "side", peek.side());
            return candidate;
        }
        return rejected(level, e, m, draft, now, own, failed.isEmpty() ? "WINDOW_RECHECK" : String.join("|", failed));
    }

    private boolean walkable(ServerLevel level, CoverField field, Pillager p, Foot goal) {
        return walkable(level, field, p, goal, null, "");
    }

    private boolean walkable(ServerLevel level, CoverField field, Pillager p, Foot goal, Set<String> failed, String leg) {
        var delta = CoverField.center(goal).subtract(p.position());
        var swept = p.getBoundingBox().expandTowards(delta);
        if (!(Math.abs(delta.y) <= .2 && delta.horizontalDistanceSqr() <= 2.25)) return blocked(failed, leg + "STEP");
        if (!field.walkable(goal)) return blocked(failed, leg + "TERRAIN");
        if (!HazardSensor.cool(level, new BlockPos(goal.x(), goal.y(), goal.z()))) return blocked(failed, leg + "HAZARD");
        if (!level.noCollision(p, swept)) return blocked(failed, leg + "COLLISION");
        if (!level.getEntities(p, swept, other -> other instanceof LivingEntity && other.isAlive() && !other.isSpectator())
                .isEmpty()) return blocked(failed, leg + "ENTITY");
        return true;
    }

    private boolean windowOpen(ServerLevel level, Encounter e, CoverField field, Pillager p, Encounter.Member m, long now) {
        var failed = TacticalTrace.enabled() ? new LinkedHashSet<String>() : null;
        boolean open = windowOpen(level, e, field, p, m, now, failed);
        if (!open && failed != null) TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_RECHECK_REJECTED",
                "plan", issued, "sector", focus, "phase", phase, "side", window.side(),
                "hide", cover.hide(), "exit", window.feet(), "pos", p.position(), "shots", burst.shots,
                "grantedAge", now - granted, "entryAge", now - entry.tick(),
                "reason", failed.isEmpty() ? "WINDOW_RECHECK" : String.join("|", failed));
        return open;
    }

    private static boolean blocked(Set<String> failed, String reason) {
        if (failed != null) failed.add(reason);
        return false;
    }

    private boolean windowOpen(ServerLevel level, Encounter e, CoverField field, Pillager p, Encounter.Member m,
                               long now, Set<String> failed) {
        var end = CoverField.center(window.feet());
        var eye = end.add(0, p.getEyeHeight(), 0);
        var threats = e.cover.threats;
        if (threats.isEmpty()) return blocked(failed, "NO_THREAT");
        if (PeekController.closeQuarters(end, threats.getFirst())) return blocked(failed, "CLOSE_EXIT");
        if (PeekController.closeQuarters(p.position(), threats.getFirst())) return blocked(failed, "CLOSE_HIDE");
        if (!PeekController.corridor(field, cover.hide(), window, threats)) return blocked(failed, "CORRIDOR");
        double range = areaRange(m.role, FireControl.range(m.role, e.environment));
        var point = PeekController.shoulder(field, end, cover.hide(), window, threats, range);
        if (point != PeekController.FiringPoint.PASS) return blocked(failed, "FIRING_POINT_" + point);
        if (!walkable(level, field, p, cover.hide(), failed, "HIDE_")) return false;
        if (!walkable(level, field, p, window.feet(), failed, "EXIT_")) return false;
        if (!SquadManager.get(level).occupancy.free(e.id, id, null, window.feet(), now)) return blocked(failed, "OCCUPIED");
        if (phase == Phase.EXPOSED) return true;
        if (!entry.fresh(e.target, now, 12)) return blocked(failed, "STALE");
        if (!(eye.distanceTo(entry.point()) <= range)) return blocked(failed, "OUTOFRANGE");
        return FireControl.laneFrom(level, e, p, eye, entry.point(), failed == null ? null : verdict -> {
            if (verdict != P0Diagnostics.Lane.PASS) failed.add("LANE_" + verdict);
        });
    }

    private void trace(ServerLevel level, Encounter e, String stage, Object reason, long now) {
        var m = e.members.get(id);
        TacticalTrace.log(level, e, m, "TEAM_EXPOSURE", "plan", issued, "sector", focus, "stage", stage,
                "reason", reason, "hide", cover.hide(), "exit", window.feet(), "shots", burst.shots,
                "zero", burst.shots == 0, "pair", burst.shots >= 2, "continued", burst.continued,
                "exposedTicks", exposed < 0 ? 0 : (back < 0 ? now : back) - exposed,
                "holdUntil", m == null ? -1 : m.peekHoldUntil);
    }

    void withdraw(ServerLevel level, Encounter e, long now, String reason) {
        if (phase == Phase.WITHDRAW) return;
        phase = Phase.WITHDRAW;
        back = now;
        trace(level, e, "retreat", reason, now);
    }

    /** Also used on CQB takeover: never stop another controller's path or release its exit. */
    void release(ServerLevel level, Encounter e, long now, String reason) {
        var m = e.members.get(id);
        if (m != null) {
            if (SquadManager.get(level).occupancy.owns(e.id, id, cover.hide(), false, now))
                CoverCoordinator.release(level, e, m, false, reason);
            m.coverAfter = Math.max(m.coverAfter, now + 12);
        }
        trace(level, e, "release", reason, now);
    }

    private static void step(Pillager p, Foot foot) {
        var goal = CoverField.center(foot);
        p.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, MovementState.WALK.speedMultiplier());
    }

    /** Compare the same longitudinal coordinate and height, not a point closer to the exit.
     * Single cardinal step only. A missing first sample or overshoot must not invent a path. */
    record OutboundPath(Vec3 axis, Vec3 straight) {
        static OutboundPath at(Foot hide, Foot exit, Vec3 start, Vec3 pos) {
            var goal = CoverField.center(exit);
            boolean alongX = hide.x() != exit.x();
            var axis = alongX ? new Vec3(pos.x, pos.y, goal.z) : new Vec3(goal.x, pos.y, pos.z);
            if (start == null) return new OutboundPath(axis, null);
            double fraction = alongX ? (pos.x - start.x) / (goal.x - start.x)
                                     : (pos.z - start.z) / (goal.z - start.z);
            if (!(fraction >= 0 && fraction <= 1)) return new OutboundPath(axis, null);
            var straight = alongX ? new Vec3(pos.x, pos.y, start.z + fraction * (goal.z - start.z))
                                  : new Vec3(start.x + fraction * (goal.x - start.x), pos.y, pos.z);
            return new OutboundPath(axis, straight);
        }
    }

    /** Sample before overwriting MoveControl. Only an already vetoed step pays for comparison rays. */
    private void traceOutbound(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, CoverField field,
                               long now, PeekController.Protection protection) {
        var pos = p.position();
        var goal = CoverField.center(window.feet());
        var control = p.getMoveControl();
        var threats = e.cover.threats;
        boolean walking = protection == PeekController.Protection.COVERED;
        TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_OUTBOUND", "plan", issued, "sector", focus,
                "action", walking ? "STEP" : "VETO", "grantedAge", now - granted, "pos", pos, "goal", goal,
                "gap", previousStep == null ? -1 : now - previousStepAt,
                "moved", previousStep == null ? null : pos.subtract(previousStep), "velocity", p.getDeltaMovement(),
                "remainingMilli", Math.round(1000 * pos.subtract(goal).horizontalDistance()),
                "collision", p.horizontalCollision, "yaw", p.getYRot(), "speed", p.getSpeed(),
                "walkModifier", MovementState.WALK.speedMultiplier(), "wantedActive", control.hasWanted(),
                "wantedBefore", new Vec3(control.getWantedX(), control.getWantedY(), control.getWantedZ()),
                "modifierBefore", control.getSpeedModifier());
        if (walking) {
            previousStep = pos;
            previousStepAt = now;
            return;
        }
        var path = OutboundPath.at(cover.hide(), window.feet(), departure, pos);
        TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_PATH_AUDIT", "plan", issued, "sector", focus,
                "actual", protection, "start", departure, "previous", previousStep,
                "previousNow", previousStep == null ? null : PeekController.protectionCheck(field, previousStep, STANDING, threats),
                "sameThreats", departureThreats == null ? null : departureThreats.equals(threats),
                "actualVsStartThreats", departureThreats == null ? null : PeekController.protectionCheck(field, pos, STANDING, departureThreats),
                "straight", path.straight(), "straightProtection", path.straight() == null ? null
                        : PeekController.protectionCheck(field, path.straight(), STANDING, threats),
                "axis", path.axis(), "axisProtection", PeekController.protectionCheck(field, path.axis(), STANDING, threats),
                "axisArrived", PeekController.arrived(path.axis(), window.feet()));
    }

    private String expose(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, CoverField field, long now) {
        if (!focus.equals(e.target) || now >= until || e.withdrawing()) return "order_lost";
        if (until - now <= 14) return "return_budget";
        if (now < m.hurtUntil) return "injured";
        if (TeamPhaseDirector.pinned(m, now)) return "near_miss_hold";
        if (!TeamPhaseDirector.fit(p) || p.isSprinting() || m.needsDraw || now < m.relocateUntil
                || m.reloadStarted >= 0 || !p.getNavigation().isDone()) return "unready";
        if (!windowOpen(level, e, field, p, m, now)) return "window_lost";
        GunnerBrain.stance(m, p, true, false);
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!TeamPhaseDirector.operable(m, g) || g.loadedRounds() < (phase == Phase.HIDDEN ? 6 : 1)
                || !g.gunId().toString().equals(m.weapon) || m.role.needsWarningShot() && !m.warned) return "gun_lost";
        boolean posed = m.aiming && g.aiming() && !g.prone() && !m.prone;
        boolean ready = g.canFire() && g.shootCooldownMs() <= 0 && now >= m.nextShot;
        if (phase == Phase.HIDDEN) {
            if (!ready || !PeekController.arrived(p.position(), cover.hide())
                    || !PeekController.protectedAt(field, p.position(), STANDING, e.cover.threats)) return "hide_or_gun_lost";
            if (!posed) return now - granted < 3 ? null : "not_raised";
            m.aimSince = now;
            m.burst = 0;
            phase = Phase.PEEK_OUT;
            if (TacticalTrace.enabled()) {
                departure = p.position();
                departureThreats = List.copyOf(e.cover.threats);
            }
            trace(level, e, "start", "ready", now);
        }
        if (!posed || m.aimSince < 0) return "stance_lost";
        double range = areaRange(m.role, FireControl.range(m.role, e.environment));
        var firingPoint = PeekController.shoulder(field, p.position(), cover.hide(), window, e.cover.threats, range);
        boolean at = firingPoint == PeekController.FiringPoint.PASS;
        if (phase == Phase.PEEK_OUT) {
            if (now - granted >= 14 || !ready) return "exit_timeout_or_unready";
            if (!at) {
                var protection = PeekController.protectionCheck(field, p.position(), STANDING, e.cover.threats);
                if (TacticalTrace.enabled()) traceOutbound(level, e, m, p, field, now, protection);
                if (protection != PeekController.Protection.COVERED) {
                    if (TacticalTrace.enabled()) TacticalTrace.log(level, e, m, "TEAM_EXPOSURE_EARLY",
                            "plan", issued, "sector", focus, "phase", phase, "pos", p.position(),
                            "block", p.blockPosition(), "hide", cover.hide(), "exit", window.feet(),
                            "exitCenter", CoverField.center(window.feet()), "grantedAge", now - granted,
                            "windowSide", window.side(), "shots", burst.shots,
                            "firingPoint", firingPoint, "protection", protection, "entryAge", now - entry.tick());
                    return "early_exposure";
                }
                var aim = entry.point();
                p.getLookControl().setLookAt(aim.x, aim.y, aim.z, 30, 25);
                step(p, window.feet());
                return null;
            }
            phase = Phase.EXPOSED;
            exposed = now;
            m.aimSince = now; // The outbound walk is not stable aim time.
            trace(level, e, "exposed", PeekController.arrived(p.position(), window.feet()) ? "window" : "shoulder", now);
        }
        if (!at || burst.expired(exposed, now)) return "window_or_budget";
        var advice = TacticAdvisor.advise(m.local.primary(now));
        boolean visible = Perception.visible(level, e, p, CombatTarget.resolve(level, e), FireControl.range(m.role, e.environment));
        if (visible) {
            if (!FireControl.clearShot(level, e, m, p, now) || !focus.equals(e.target)) return "direct_lane_blocked";
            burst.seen(new Observation(focus, m.sight, now));
        }
        boolean still = PeekController.settled(p.getNavigation().isDone(), p.getDeltaMovement());
        if (!still) m.aimSince = now;
        boolean settled = still && now - m.aimSince >= FireControl.delay(e, m, advice, false);
        // A blind entry can finish its pair on the original personal report, never on a squad refresh.
        var intent = origin.source() == Source.SELF_BODY && !visible && burst.lastVisible == null && burst.shots == 1
                ? Intent.SUPPRESSIVE_BURST : burst.intent(visible, settled, focus, now);
        if (intent == null) return "continuation_expired";
        var point = origin.pointFor(burst);
        if (point == null) return "no_personal_followup";
        if (!point.fresh(focus, now, 12) || p.getEyePosition().distanceTo(point.point()) > range
                || !FireControl.lane(level, e, p, point.point())) return "no_safe_lane";
        if (!ready) return burst.shots > 0 && (g.shootCooldownMs() > 0 || now < m.nextShot) ? null : "not_ready";
        if (!TaczGunAdapter.ads(p).ready()) return null; // real ADS only; lease and sample expiry keep running
        var result = intent == Intent.AIMED_FIRE
                ? FireControl.fire(level, e, m, p, now, advice, OrderType.HOLD, false, 6)
                : FireControl.fireSuppression(level, e, m, p, now, OrderType.SUPPRESS, point.point(), false);
        boolean fired = burst.record(intent, result, now);
        TacticalTrace.log(level, e, m, "TEAM_EXPOSURE", "plan", issued, "sector", focus, "stage", "attempt",
                "intent", intent, "result", result, "shots", burst.shots, "visible", visible,
                "burstRecorded", fired, "side", window.side(), "grantedAge", now - granted,
                "source", intent == Intent.SUPPRESSIVE_ENTRY ? origin.source() : Source.SELF_BODY,
                "sampleAge", now - point.tick(), "exposedTicks", now - exposed);
        if (!fired) return "trigger_" + result;
        e.phase.recordShot(level, e, m, now, result, intent.name(), false);
        if (origin.source() == Source.TEAM_AREA && burst.lastVisible == null) return "team_entry_only";
        if (result == FireControl.Outcome.LAST_SHOT || g.loadedRounds() <= 1 || burst.lastVisible == null && burst.shots >= 2
                || burst.shots >= 6 || burst.continued >= 2) return "burst_end";
        return null;
    }

    /** True means the controller has released its reservation and must be discarded. */
    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var manager = SquadManager.get(level);
        var terrain = manager.arena.terrain();
        var field = terrain == null ? null : new CoverField(level, terrain);
        boolean owned = field != null && manager.occupancy.owns(e.id, id, cover.hide(), false, now)
                && CoverCoordinator.reserve(level, e, m, cover.id(), cover.hide(), now);
        if (phase != Phase.WITHDRAW) {
            String reason = owned ? expose(level, e, m, p, field, now) : "lease_lost";
            if (reason == null) return false;
            withdraw(level, e, now, reason);
        }
        TeamPhaseDirector.lower(m, p);
        GunnerBrain.stop(m, p);
        boolean safe = owned && CoverTactics.assess(field, cover.hide(), e.cover.threats).status() == Status.SAFE;
        boolean home = safe && PeekController.arrived(p.position(), cover.hide())
                && PeekController.protectedAt(field, p.position(), STANDING, e.cover.threats);
        if (!home && safe && now - back < 14 && walkable(level, field, p, cover.hide())) {
            step(p, cover.hide());
            return false;
        }
        release(level, e, now, home ? "protected_return" : "return_blocked_or_timeout");
        return true;
    }
}
