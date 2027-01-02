package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.PlayerPace;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.RunTurnPolicy;
import com.example.tacztactical.core.ContactManeuverPolicy;
import com.example.tacztactical.core.ContactReactionPolicy;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.doctrine.DoctrineProfile;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.EnvironmentTactics;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Local decisions use only a sampled sight point or a remembered clue, never the target entity. */
final class GunnerBrain {
    /** Four seconds without a fresh team sighting or confirmed hit makes the old locus a lead, not a target. */
    static final long STALE_CONTACT_TICKS = 80;
    private static final ResourceLocation VANILLA_SPRINT_MODIFIER = ResourceLocation.withDefaultNamespace("sprinting");
    private GunnerBrain() {}

    static void tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, int index) {
        // Restored members have no transient loadout yet. Sample before their first movement or aim.
        if (m.weapon == null) TaczGunAdapter.snapshot(p).filter(state -> state.gunId() != null)
                .ifPresent(state -> FireControl.observeLoadout(level, e, m, state));
        if (m.role == Role.SNIPER && (e.withdrawing() || WoundedCombat.critical(p))) m.sniper.cancel(m, p);
        // Only an established last stand can borrow the team's checked walk. On contact,
        // rejection or interruption, defend/service the real weapon in this same tick.
        if (e.arena && m.wounded.lastStand() && WoundedCombat.critical(p)
                && e.breaker.execute(level, e, m, p, now)) return;
        if (m.wounded.tick(level, e, m, p, now)) {
            e.breaker.interrupt(level, e, m, p, now, "wounded");
            return;
        }
        maintainRunGait(level, e, m, p, now);
        if (e.arena && !e.soloCaptain && e.conflict.execute(level, e, m, p, now)) {
            e.breaker.interrupt(level, e, m, p, now, "conflict");
            return;
        }
        if (e.arena && m.role != Role.SNIPER && e.breaker.execute(level, e, m, p, now)) return;
        if (m.fieldReload.tick(level, e, m, p, now)) {
            if (m.role == Role.SNIPER) m.sniper.cancel(m, p);
            return;
        }
        if (m.role == Role.SNIPER && !e.withdrawing()) {
            if (e.reactingToFirstContact(now)) reactToFirstContact(level, e, m, p, now);
            else if (e.target != null || !e.monsters.tick(level, e, m, p, now)) m.sniper.tick(level, e, m, p, now);
            return;
        }
        if (e.arena && !e.soloCaptain && e.phase.execute(level, e, m, p, now)) return;
        if (!e.soloCaptain && e.shortRange.tick(level, e, m, p, now, false)) return;
        if ((!e.arena || e.target == null) && e.monsters.tick(level, e, m, p, now)) return;
        m.terrain.tick(level, e, m, p, now, m.peek == null && now < m.nextMove);
        if (p.getNavigation().isDone()) movement(m, p, MovementState.WALK);
        boolean sighted = m.sight != null && now - m.sightAt <= 10;
        if (e.target == null && m.peek != null) m.peek.cancel(level, e, m, p, now, "no_target", false);
        if (needsSearch(e, m, sighted, now) && SquadManager.get(level).arena.fighting()) {
            search(level, e, m, p, now);
            return;
        }
        if (e.target == null) {
            if (sighted && m.role == Role.SNIPER) {
                stop(m, p);
                look(p, m.sight);
                stance(m, p, true, e.environment.kind() != EnvironmentKind.OPEN);
            } else {
                stance(m, p, false, m.role == Role.BOUNTY_HUNTER && e.environment.kind() != EnvironmentKind.OPEN);
                if (m.role != Role.BOUNTY_HUNTER && now >= m.nextMove) {
                    m.nextMove = now + 70 + p.getRandom().nextInt(50);
                    move(level, e, m, p, e.anchor.add(p.getRandom().nextInt(11) - 5, 0, p.getRandom().nextInt(11) - 5), false);
                }
            }
            return;
        }
        if (e.reactingToFirstContact(now)) {
            reactToFirstContact(level, e, m, p, now);
            return;
        }
        Pillager captain = SquadManager.loaded(level, e, e.captain);
        boolean linked = !e.soloCaptain && captain != null && captain.isAlive()
                && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p));
        OrderType order = e.command != null && e.command.canStart(now, captain != null, linked)
                ? e.command.type() : OrderType.HOLD;
        var advice = TacticAdvisor.advise((linked ? e.reports : m.local).primary(now));
        // A clean sighting can provide fallback direct fire, but it must not erase the reaction
        // to cover. PeekController owns approach, hide, peek and trigger whenever it is assigned.
        double targetDistance = m.sight == null ? Double.POSITIVE_INFINITY : m.sight.distanceTo(p.getEyePosition());
        var personalGun = TaczGunAdapter.snapshot(p).orElse(null);
        boolean directFire = m.peek == null && !e.phase.occupied(m.id) && !e.withdrawing()
                && TeamPhaseDirector.operable(m, personalGun) && personalGun.loadedRounds() > 0
                && (personalGun.canFire() || p.isSprinting()) && personalGun.shootCooldownMs() <= 0
                && m.reloadStarted < 0 && !m.fieldReload.moving() && !m.needsDraw && now >= m.relocateUntil
                && (now >= m.nextShot || m.aimSince >= 0 && m.burst == 0 && m.nextShot - now <= 2)
                && (sighted || e.soloCaptain) && FireControl.clearShot(level, e, m, p, now)
                && shouldStopForShot(m.role, e.environment, true, p.getEyePosition().distanceTo(m.sight), SquadTactics.health(p));
        if (directFire) sighted = true;
        if (directFire) {
            if (m.directFireSince < 0) {
                m.directFireSince = now;
                TacticalTrace.log(level, e, m, "FIRE_PRIORITY", "distance", m.sight.distanceTo(p.getEyePosition()),
                        "range", FireControl.range(m.role, e.environment), "pos", p.position(), "order", order);
            }
            if (!p.getNavigation().isDone() || m.movement != MovementState.WALK || p.isSprinting()) stop(m, p);
            m.coverAfter = now + 20;
        } else {
            m.directFireSince = -1;
            if (m.peek != null && m.peek.tick(level, e, m, p, now, advice, order, linked)) return;
            if (e.arena && (p.getNavigation().isDone() || m.terrain.front.returning(m.terrain))
                    && m.terrain.front.recover(level, e, m, p, now)) return;
        }
        boolean forming = !e.arena && !directFire && linked && e.openLine.walk(level, e, m, p, now);
        // Walking in the open is never empty transit: if this is not a moment to run to cover,
        // the muzzle stays up and real suppressive rounds go toward the last observed enemy point.
        boolean movingNow = inMotion(p);
        boolean preciseMovingShot = sighted && now >= m.relocateUntil && m.role != Role.MACHINE_GUNNER
                && !m.role.needsWarningShot();
        if (!directFire && m.advancePermit && m.peek == null && m.movement == MovementState.WALK && movingNow
                && armedForWalkingSuppression(e, m, p, now) && !preciseMovingShot) {
            Vec3 point = sighted && m.sight != null ? m.sight : e.lastSeen.add(0, Math.max(.8, p.getEyeHeight() * .6), 0);
            if (m.aimSince < 0) m.aimSince = now;
            look(p, point);
            stance(m, p, true, false);
            FireControl.fireSuppression(level, e, m, p, now, order, point, true);
            return;
        }
        Vec3 contact = sighted ? m.sight : e.lastSeen != null ? e.lastSeen : e.clue;
        if (contact == null) { halt(m, p); return; }
        boolean delivered = e.environment.kind() != EnvironmentKind.OPEN && linked && e.command != null
                && now == e.command.deliveryTick() && now >= m.relocateUntil && now >= m.coverAfter;
        if (!directFire && !forming && (now >= m.nextMove || delivered)) {
            m.nextMove = now + (e.profile.aggression() >= .75 ? 12 : 16) + m.slot % 4;
            position(level, e, m, p, contact, sighted, advice, order, linked, now, index);
        }
        if (!m.movement.canShoot() || p.isSprinting()) {
            stance(m, p, false, false);
            m.aimSince = -1;
            m.burst = 0;
            return;
        }
        look(p, contact);
        boolean stationary = p.getNavigation().isDone() && p.getDeltaMovement().horizontalDistanceSqr() < 0.003;
        // Do not turn braking inertia or an advance into new walking fire.
        boolean aim = sighted && directFire;
        stance(m, p, aim, e.environment.kind() != EnvironmentKind.OPEN && m.role.needsWarningShot()
                && stationary && contact.distanceToSqr(p.position()) > 12 * 12);
        if (!aim) {
            m.aimSince = -1;
            m.burst = 0;
            if (Math.floorMod(now + m.slot, 20) == 0) FireControl.service(level, e, m, p, now, true);
            return;
        }
        if (m.aimSince < 0) {
            m.aimSince = now;
            TacticalTrace.log(level, e, m, "AIM_WAIT", "order", order, "targetDist", p.position().distanceTo(contact),
                    "prone", m.prone, "stationary", stationary);
        }
        if (stationary && now >= m.nextShot) FireControl.fire(level, e, m, p, now, advice, order, false);
    }

    /** Pure direct-fire eligibility from own confirmed sighting, role range and survival. */
    static boolean shouldStopForShot(Role role, BattleEnvironment environment, boolean sighted, double distance, double health) {
        return sighted && health > WithdrawalPolicy.CRITICAL_HEALTH
                && distance <= FireControl.range(role, environment);
    }

    /** A roster replacement has an ID but no coordinates. Let any outstanding peek retire first. */
    static boolean needsSearch(Encounter e, Encounter.Member m, boolean sighted) {
        return e.arena && m.peek == null && (e.target == null || !sighted && e.lastSeen == null && e.clue == null);
    }

    /**
     * Runtime re-contact gate. A retained lastSeen/clue must not permanently pin a team to a cold spot.
     * Only freshness of real team observations or confirmed hits counts; no hidden enemy state is read.
     * While a cover sortie is active its controller decides when to release; the other members fan out.
     */
    static boolean needsSearch(Encounter e, Encounter.Member m, boolean sighted, long now) {
        if (e.arena && m.peek == null && e.target != null && !sighted) {
            // seenAt also covers a hidden-hit sector while lastSeen is null; it is never invented by search.
            long fresh = Math.max(e.lastVisualAt, Math.max(e.lastHitAt, e.seenAt));
            if (fresh >= 0 && fresh <= now && now - fresh > STALE_CONTACT_TICKS) return true;
        }
        return needsSearch(e, m, sighted);
    }

    /** Sweep from both deployments through midfield and across the opposite half, then change lanes. */
    static Vec3 waypoint(Vec3 home, Vec3 rival, int slot, int leg) {
        double fraction = switch (leg % 4) {
            case 0 -> .35;
            case 1 -> .64;
            case 2 -> .90;
            default -> .54;
        };
        int lane = Math.floorMod((long) slot + 1 + leg / 4, 3) - 1;
        Vec3 side = new Vec3(home.z - rival.z, 0, rival.x - home.x).normalize();
        return home.lerp(rival, fraction).add(side.scale(lane * (leg % 4 == 3 ? -6 : 3)));
    }

    /** Project only onto surveyed dry ground connected to this member. TerrainWalker checks live hazards. */
    static Vec3 searchGoal(TerrainMap map, BlockPos feet, Vec3 waypoint) {
        int sx = feet.getX() - map.originX(), sz = feet.getZ() - map.originZ();
        if (!map.ground(sx, sz)) return null;
        int x = (int) Math.floor(waypoint.x) - map.originX(), z = (int) Math.floor(waypoint.z) - map.originZ();
        int from = map.index(sx, sz);
        Vec3 best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (int dz = -3; dz <= 3; dz++) for (int dx = -3; dx <= 3; dx++) {
            if (!map.ground(x + dx, z + dz) || !map.dryConnected(from, map.index(x + dx, z + dz))) continue;
            int y = map.height(x + dx, z + dz);
            if (Math.abs(y - feet.getY()) > 4) continue;
            Vec3 center = new Vec3(map.originX() + x + dx + .5, y, map.originZ() + z + dz + .5);
            double score = center.subtract(waypoint).horizontalDistanceSqr();
            if (score < distance) { best = center; distance = score; }
        }
        return best;
    }

    static boolean advanceSearchLeg(Encounter.Member m, Vec3 position, Vec3 goal, long now) {
        if (goal != null && position.distanceToSqr(goal) > 1.5 * 1.5 && now - m.searchSince < 160) return false;
        m.searchLeg++;
        m.nextMove = m.searchSince = now + 10 + m.slot % 5;
        return true;
    }

    private static void search(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var manager = SquadManager.get(level);
        Encounter rival = manager.squads.get(e.rival);
        var map = manager.arena.terrain();
        if (!e.hostile(rival) || map == null || e.withdrawing()) { halt(m, p); return; }
        stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
        if (m.searchSince < 0) {
            stop(m, p);
            m.nextMove = m.searchSince = now + 4L * m.slot;
        }
        var probe = e.breaker.search.sweep(e, rival, m, now);
        Vec3 waypoint = probe == null ? waypoint(e.anchor, rival.anchor, m.slot, m.searchLeg) : probe.point();
        look(p, waypoint.add(0, 1.5, 0));
        if (m.terrain.front.returning(m.terrain) && m.terrain.front.recover(level, e, m, p, now)) return;
        if (now < m.nextMove) return;
        Vec3 goal = searchGoal(map, p.blockPosition(), waypoint);
        if (advanceSearchLeg(m, p.position(), goal, now)) {
            if (m.terrain.front.recover(level, e, m, p, now)) return;
            stop(m, p);
            return;
        }
        var eye = CoverFront.eye(e, m, now);
        // The search clock belongs to the original sweep leg, not a temporary follow station.
        var sweep = goal;
        goal = CaptainScreen.adjust(level, e, m, p, goal, rival.anchor, eye, now);
        if (!m.terrain.front.permitSearch(level, e, m, p, now, goal, eye)) {
            m.nextMove = now + 10;
            if (!m.terrain.front.recover(level, e, m, p, now)) stop(m, p);
            return;
        }
        if (now == m.searchSince) TacticalTrace.log(level, e, m, "SEARCH_ADVANCE", "leg", m.searchLeg, "goal", goal,
                "source", probe == null ? "SWEEP" : probe.source());
        m.nextMove = now + 10;
        boolean sent = m.terrain.search(level, e, m, p, goal, eye != null || !goal.equals(sweep));
        if ((!sent || m.terrain.stalledStation(goal)) && !m.terrain.front.recover(level, e, m, p, now)) stop(m, p);
    }

    /** Fan out around the last report. Changing bounds change sectors, not the remembered contact. */
    static Vec3 sweepPoint(Vec3 home, Vec3 contact, int slot, long bound) {
        Vec3 axis = SquadTactics.away(contact, home);
        Vec3 side = new Vec3(-axis.z, 0, axis.x);
        long sector = Math.floorMod(bound + slot * 3L, 8);
        double radius = 3 + Math.floorMod(bound + slot, 3) * 2;
        double angle = sector * Math.PI / 4;
        return contact.add(axis.scale(radius * Math.cos(angle))).add(side.scale(radius * Math.sin(angle)));
    }

    /** One local station adjustment on a consolidation beat, never a second assault element. */
    static Vec3 supportStep(Encounter e, Encounter.Member m, Vec3 here, boolean sighted, boolean linked,
                            long now, int preferred) {
        var directive = e.directiveFor(now, linked);
        if (!e.arena || e.environment.kind() == EnvironmentKind.OPEN || m.peek != null || now < m.hurtUntil
                || directive == null || directive.advance() || directive.tempo() == Tempo.DEFENSIVE
                || !directive.baseOfFireRoles().contains(m.role) || now != e.command.deliveryTick()
                || e.lastSeen == null || e.seenAt < 0 || e.seenAt > now || now - e.seenAt > 80) return null;
        if (sighted && m.sight != null && here.distanceToSqr(m.sight) <= Math.pow(FireControl.range(m.role, e.environment), 2)) {
            return null;
        }
        Vec3 delta = e.lastSeen.subtract(here);
        if (delta.horizontalDistance() <= preferred + 4) return null;
        return here.add(new Vec3(delta.x, 0, delta.z).normalize().scale(4));
    }

    private static void position(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 contact,
                                 boolean sighted, TacticAdvisor.Advice advice, OrderType order, boolean linked, long now, int index) {
        Vec3 here = p.position();
        if (e.withdrawing()) {
            if (WithdrawalPolicy.movementForLeg(index, e.leg) == MovementState.RUN && here.distanceToSqr(e.rear) > 9) {
                move(level, e, m, p, e.rear, true);
            } else stop(m, p);
            return;
        }
        Vec3 away = SquadTactics.away(here, contact);
        int side = ((m.slot + m.shots / 3) & 1) == 0 ? 1 : -1;
        Vec3 flank = new Vec3(away.z * side, 0, -away.x * side);
        double distance = here.distanceTo(contact);
        if (SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) {
            if (m.fallback == null) {
                m.fallback = cover(level, p, here.add(away.scale(7)), contact, flank);
                Vec3 rear = SquadTactics.surface(level, m.fallback);
                if (rear != null && Math.abs(rear.y - here.y) <= 3 && SquadTactics.reachable(level, p, rear)) {
                    m.fallback = rear;
                    m.fallbackUntil = now + 80;
                    TacticalTrace.log(level, e, m, "RETREAT_REAR", "goal", rear, "until", m.fallbackUntil, "health", p.getHealth());
                } else m.fallback = here; // No real route: hold. Never pick a new point every frame.
            }
            if (now < m.fallbackUntil && here.distanceToSqr(m.fallback) > 4) move(level, e, m, p, m.fallback, true);
            else stop(m, p);
            return;
        }
        if (now < e.holdUntil) { stop(m, p); return; }
        if (now < m.relocateUntil) {
            Vec3 destination = cover(level, p, here.add(flank.scale(3)), contact, flank);
            move(level, e, m, p, destination, true);
            TacticalTrace.log(level, e, m, "RELOCATE", "goal", destination, "until", m.relocateUntil,
                    "moving", !p.getNavigation().isDone(), "order", order);
            m.nextMove = m.relocateUntil;
            return;
        }
        if (e.soloCaptain) {
            // A local walk only, never a synthetic advancePermit. Terrain/navigation still validate the leg.
            Vec3 goal = here.add(away.scale(-Math.min(6, Math.max(0, distance - 5)))).add(flank.scale(1.5));
            if (distance > 5 && HazardSensor.cool(level, BlockPos.containing(goal))
                    && m.terrain.move(level, e, m, p, goal, MovementState.WALK)) {
                TacticalTrace.log(level, e, m, "SOLO_ADVANCE", "distance", distance, "goal", goal);
            } else stop(m, p);
            return;
        }
        // Advance is a separately authorized state. Without a current mover lease, only
        // PeekController's short cover exposure may move this member; no push, relay or drift.
        if (!m.advancePermit) {
            if (m.role == Role.ASSAULTER || m.role == Role.SHOTGUNNER) {
                // Do not drift off the protected shoulder while waiting for the next mover lease.
                stop(m, p);
                return;
            }
            // A fire supporter without a dome is not allowed to remain a stationary open target:
            // take a short defensive side/rear step. move() then either runs it or keeps firing.
            if (sighted && distance > ContactManeuverPolicy.PISTOL_ADVANTAGE_BLOCKS)
                shiftInsteadOfStanding(level, e, m, p, here, away, flank, now);
            else stop(m, p);
            return;
        }
        if (e.arena && e.target != null && now >= e.holdUntil
                && e.shortRange.forwardHold(level, e, m, p, now, true)) return;
        boolean open = e.environment.kind() == EnvironmentKind.OPEN;
        var directive = e.directiveFor(now, linked);
        boolean bound = m.advancePermit && directive != null && directive.advance();
        int preferred = EnvironmentTactics.preferredRange(e.profile, m.role, e.environment, advice);
        if (m.role == Role.ASSAULTER || m.role == Role.SHOTGUNNER) {
            if (e.awaitingDirective(now, linked) || !open && directive != null && !bound) stop(m, p);
            else e.shortRange.orderedAdvance(level, e, m, p, now);
            return;
        }
        if (e.awaitingDirective(now, linked) || !open && directive != null && !bound) {
            Vec3 step = supportStep(e, m, here, sighted, linked, now, preferred);
            var map = step == null ? null : SquadManager.get(level).arena.terrain();
            Vec3 goal = map == null ? null : searchGoal(map, p.blockPosition(), step);
            goal = commandGoal(level, e, m, p, goal, contact, now);
            if (goal != null && here.distanceToSqr(goal) <= 25 && goal.distanceTo(e.lastSeen) < here.distanceTo(e.lastSeen) - 1
                    && m.terrain.move(level, e, m, p, goal, MovementState.WALK)) {
                m.nextMove = e.nextOrder;
                TacticalTrace.log(level, e, m, "SUPPORT_STEP", "goal", goal, "order", order, "seenAt", e.seenAt);
                return;
            }
            if (sighted && !ContactManeuverPolicy.mayStopMovementToFire(distance)) {
                shiftInsteadOfStanding(level, e, m, p, here, away, flank, now);
            } else stop(m, p);
            return;
        }
        boolean push = bound || m.advancePermit && CoverCoordinator.pushes(e, m.role, advice, linked, now);
        if (!sighted) {
            if (!open && push && e.arena) {
                var map = SquadManager.get(level).arena.terrain();
                long beat = directive == null ? now / 48 : e.orderIndex / 2;
                Vec3 waypoint = distance > 9 ? contact.add(flank.scale(1 + m.slot % 3))
                        : sweepPoint(e.anchor, contact, m.slot, beat);
                Vec3 goal = map == null ? null : searchGoal(map, p.blockPosition(), waypoint);
                goal = commandGoal(level, e, m, p, goal, contact, now);
                if (goal == null || !m.terrain.move(level, e, m, p, goal, tacticalMovement(m, distance > 13))) {
                    stop(m, p);
                } else if (TacticalTrace.enabled()) {
                    TacticalTrace.log(level, e, m, "CONTACT_SWEEP", "goal", goal, "order", order,
                            "contact", contact, "seenAt", e.seenAt, "coordinated", bound);
                }
                return;
            }
            Vec3 goal = contact.add(flank.scale(1 + m.slot % 4));
            if (here.distanceToSqr(goal) < 4) goal = contact.add(flank.scale(-4));
            move(level, e, m, p, commandGoal(level, e, m, p, goal, contact, now), distance > 24);
            return;
        }
        switch (m.role) {
            case MACHINE_GUNNER -> {
                if (ContactManeuverPolicy.mayStopMovementToFire(distance)) stop(m, p);
                else shiftInsteadOfStanding(level, e, m, p, here, away, flank, now);
            }
            case SNIPER, BOUNTY_HUNTER -> {
                if (distance < 9 && here.distanceToSqr(e.anchor) < 12 * 12) move(level, e, m, p, here.add(away.scale(6)), true);
                else if (ContactManeuverPolicy.mayStopMovementToFire(distance)) stop(m, p);
                else shiftInsteadOfStanding(level, e, m, p, here, away, flank, now);
            }
            case RIFLEMAN, CAPTAIN -> {
                boolean stepBack = open ? advice.keepDistance() && distance < 13 || e.profile.caution() >= .8 && distance < 18
                        : (advice.keepDistance() || e.profile.caution() >= .8) && distance < preferred * .55;
                if (stepBack && here.distanceToSqr(e.anchor) < 12 * 12) {
                    move(level, e, m, p, here.add(away.scale(4)).add(flank.scale(2)), false);
                } else if (distance > preferred + (open ? 8 : 4)) {
                    Vec3 goal = contact.add(away.scale(preferred));
                    if (order == OrderType.FLANK) goal = goal.add(flank.scale(5));
                    move(level, e, m, p, commandGoal(level, e, m, p, goal, contact, now), distance > 40);
                } else if (open && m.role == Role.CAPTAIN && e.profile.aggression() < .75 && here.distanceToSqr(e.anchor) > 7 * 7) {
                    move(level, e, m, p, commandGoal(level, e, m, p, e.anchor, contact, now), false);
                } else if (ContactManeuverPolicy.mayStopMovementToFire(distance)) stop(m, p);
                else shiftInsteadOfStanding(level, e, m, p, here, away, flank, now);
            }
        }
    }

    /** No safe firing stop is available: keep a bounded lateral bound instead of freezing in the open. */
    private static void shiftInsteadOfStanding(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                               Vec3 here, Vec3 away, Vec3 flank, long now) {
        if (m.advancePermit) {
            // No nearest forward hide available: yield the advance slot instead of wandering forward/sideways.
            m.advanceLease = now;
            stop(m, p);
            if (TacticalTrace.enabled()) TacticalTrace.log(level, e, m, "ADVANCE_YIELD", "reason", "no_forward_cover", "pos", p.position());
            return;
        }
        int side = Math.floorMod((long) m.slot + m.shots / 3 + now / 40, 2) == 0 ? 1 : -1;
        Vec3 goal = here.add(flank.scale(4 * side)).add(away.scale(1.5));
        move(level, e, m, p, goal, false);
    }

    /**
     * Opening reaction to real contact: break away from the enemy's bearing into the nearest
     * rearward cover. No trigger pull or forward relay is allowed during this one bounded bound.
     */
    private static void reactToFirstContact(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        Vec3 contact = e.lastSeen != null ? e.lastSeen : m.sight;
        if (contact == null) { halt(m, p); return; }
        stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
        if (m.reactionGoal == null) {
            Vec3 here = p.position();
            Vec3 away = SquadTactics.away(here, contact);
            // The opening retreat is real navigation that precedes team plans. Give it the same
            // full-width lateral slots as the line, otherwise it clusters everyone before any
            // later formation window can execute.
            Vec3 lateral = new Vec3(-away.z, 0, away.x);
            double lane = retreatLane(m.slot, Math.max(1, e.members.size()));
            Vec3 fallback = here.add(away.scale(ContactReactionPolicy.RETREAT_BLOCKS)).add(lateral.scale(lane));
            Vec3 covered = cover(level, p, fallback, contact, lateral);
            Vec3 goal = SquadTactics.surface(level, covered);
            if (goal == null || Math.abs(goal.y - here.y) > 3 || !SquadTactics.reachable(level, p, goal)) {
                goal = SquadTactics.surface(level, here.add(away.scale(3)).add(lateral.scale(lane)));
            }
            if (goal == null) goal = here;
            m.reactionGoal = goal;
            TacticalTrace.log(level, e, m, "CONTACT_RETREAT", "goal", goal, "contact", contact,
                    "cover", !goal.equals(SquadTactics.surface(level, fallback)),
                    "until", ContactReactionPolicy.retreatUntil(now), "range", now < e.contactReactionUntil);
        }
        if (p.position().distanceToSqr(m.reactionGoal) > 2.25) move(level, e, m, p, m.reactionGoal, true);
        else stop(m, p);
    }

    /** Centred full-line spacing for the one opening retreat bound. */
    static double retreatLane(int slot, int members) {
        return (slot - (members - 1) * .5) * com.example.tacztactical.core.team.OpenLinePolicy.SPACING;
    }

    /** Even an assault team respects a positively identified close-range threat. */
    static int preferredRange(DoctrineProfile profile, TacticAdvisor.Advice advice) {
        return EnvironmentTactics.preferredRange(profile, Role.RIFLEMAN, BattleEnvironment.of(EnvironmentKind.OPEN), advice);
    }

    /** Two candidate rays at most per reposition. Prefer hard cover; otherwise retain a lateral move. */
    private static Vec3 cover(ServerLevel level, Pillager p, Vec3 fallback, Vec3 contact, Vec3 flank) {
        for (int sign : new int[]{1, -1}) {
            Vec3 candidate = SquadTactics.surface(level, fallback.add(flank.scale(2 * sign)));
            if (candidate == null || !Perception.loadedBetween(level, candidate, contact)) continue;
            var ray = level.clip(new ClipContext(candidate.add(0, 1.3, 0), contact, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, p));
            if (ray.getType() == HitResult.Type.BLOCK && ray.getLocation().distanceToSqr(candidate) < 16) return candidate;
        }
        return fallback;
    }

    /** Only ordinary tactical moves. HazardSensor can still sprint directly out of danger. */
    static MovementState tacticalMovement(Encounter.Member m, boolean run) {
        return run && !m.handling().deliberateSupport(m.role) ? MovementState.RUN : MovementState.WALK;
    }

    private static boolean inMotion(Pillager p) {
        return !p.getNavigation().isDone() || p.getDeltaMovement().horizontalDistanceSqr() >= .003;
    }

    private static boolean armedForWalkingSuppression(Encounter e, Encounter.Member m, Pillager p, long now) {
        return e.target != null && e.lastSeen != null && e.seenAt >= 0 && e.seenAt <= now && now - e.seenAt <= 80
                && SquadTactics.health(p) > WithdrawalPolicy.CRITICAL_HEALTH;
    }

    private static Vec3 commandGoal(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                    Vec3 goal, Vec3 contact, long now) {
        if (m.role != Role.CAPTAIN || goal == null) return goal;
        var eye = CoverFront.eye(e, m, now);
        if (eye == null && m.sight != null && now >= m.sightAt && now - m.sightAt <= 10)
            eye = CoverCoordinator.point(m.sight);
        return CaptainScreen.adjust(level, e, m, p, goal, contact, eye, now);
    }

    static void move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination, boolean run) {
        long now = level.getGameTime();
        if (!run) {
            boolean armed = armedForWalkingSuppression(e, m, p, now);
            boolean recentlyHit = now < m.hurtUntil || e.lastIncomingHitAt >= 0 && now - e.lastIncomingHitAt <= 20;
            double enemyDistance = e.lastSeen == null ? Double.POSITIVE_INFINITY : p.position().distanceTo(e.lastSeen);
            if (MovementThreatPolicy.choose(armed, armed, SquadTactics.health(p), recentlyHit,
                    m.nearMissStress, enemyDistance) == MovementThreatPolicy.Mode.RUN_TO_COVER) run = true;
        }
        Vec3 delta = destination.subtract(p.position());
        MovementState mode = tacticalMovement(m, run);
        // Route the actual destination before the vanilla distance clamp can put it in a river.
        if (m.terrain.move(level, e, m, p, destination, mode)) return;
        if (delta.lengthSqr() > 14 * 14) destination = p.position().add(delta.normalize().scale(14));
        Vec3 goal = SquadTactics.surface(level, destination);
        if (goal == null || p.position().distanceToSqr(goal) < 1 || !Perception.loadedBetween(level, p.position(), goal)
                || !HazardSensor.cool(level, BlockPos.containing(goal))) {
            stop(m, p);
            return;
        }
        if (p.getNavigation().moveTo(goal.x, goal.y, goal.z, mode.speedMultiplier())
                && p.getNavigation().getPath() != null && !p.getNavigation().isDone()) movement(m, p, mode);
        else stop(m, p);
    }

    static void look(Pillager p, Vec3 point) {
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30F, 25F);
    }

    static void movement(Encounter.Member m, Pillager p, MovementState mode) {
        if (m.movement != mode && p.level() instanceof ServerLevel level && TacticalTrace.enabled()) {
            Encounter e = SquadManager.get(level).owner(p);
            if (e != null) TacticalTrace.log(level, e, m, "MOVE_MODE", "from", m.movement, "to", mode, "pos", p.position(),
                    "issuedOrder", e.command == null ? null : e.command.type(),
                    "speedAttr", p.getAttributeValue(Attributes.MOVEMENT_SPEED),
                    "speedParam", p.getAttributeValue(Attributes.MOVEMENT_SPEED) * mode.speedMultiplier());
        }
        m.movement = mode;
        if (mode == MovementState.RUN) {
            if (!m.runGaitActive && !m.runTurning) startRunWindup(p, m);
        } else cancelRunGait(p, m);
    }

    private static float travelYaw(Pillager p) {
        var path = p.getNavigation().getPath();
        if (path != null && !path.isDone() && path.getNextNodeIndex() < path.getNodeCount()) {
            Vec3 delta = Vec3.atCenterOf(path.getNodePos(path.getNextNodeIndex())).subtract(p.position());
            if (delta.horizontalDistanceSqr() > 1e-6)
                return (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        }
        return p.getYRot();
    }

    // A new subpath or validated dry step can change direction after this tick's gait update.
    // Never promote to sprint here: only maintainRunGait may finish the windup.
    static MovementState transferPace(Encounter.Member m, Pillager p, Vec3 step) {
        float desired = step == null ? travelYaw(p) : (float) Math.toDegrees(Math.atan2(p.getX() - step.x, step.z - p.getZ()));
        if (m.runGaitActive && RunTurnPolicy.sharp(m.runHeading, desired)) startRunWindup(p, m);
        return transferPace(m, p.isSprinting());
    }

    static MovementState transferPace(Encounter.Member m, boolean sprinting) {
        return m.movement == MovementState.RUN && m.runGaitActive && !m.runTurning && sprinting
                ? MovementState.RUN : MovementState.WALK;
    }

    /** Keep RUN unsuitable for instant reversal: sprinting starts after ~0.2s of turning/walking. */
    private static void startRunWindup(Pillager p, Encounter.Member m) {
        long now = p.level().getGameTime();
        m.runGaitActive = false;
        m.runTurning = true;
        m.runHeading = travelYaw(p);
        m.runTurnUntil = now + RunTurnPolicy.WINDUP_TICKS;
        p.setSprinting(false);
        p.getNavigation().setSpeedModifier(MovementState.WALK.speedMultiplier());
        if (TacticalTrace.enabled() && p.level() instanceof ServerLevel level) {
            Encounter e = SquadManager.get(level).owner(p);
            if (e != null) TacticalTrace.log(level, e, m, "RUN_WINDUP", "ticks", RunTurnPolicy.WINDUP_TICKS,
                    "heading", m.runHeading, "pos", p.position());
        }
    }

    private static void cancelRunGait(Pillager p, Encounter.Member m) {
        if (p.isSprinting()) p.setSprinting(false);
        m.runGaitActive = false;
        m.runTurning = false;
    }

    private static void enableRun(Pillager p, Encounter.Member m, ServerLevel level, Encounter e, long now) {
        m.runTurning = false;
        m.runGaitActive = true;
        p.setSprinting(true);
        // Preserve the sprint flag (visual/gun gating) but not vanilla's extra attribute modifier.
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(VANILLA_SPRINT_MODIFIER);
        p.getNavigation().setSpeedModifier(MovementState.RUN.speedMultiplier());
        if (TacticalTrace.enabled()) TacticalTrace.log(level, e, m, "RUN_READY", "heading", m.runHeading,
                "speedAttr", p.getAttributeValue(Attributes.MOVEMENT_SPEED),
                "speedParam", p.getAttributeValue(Attributes.MOVEMENT_SPEED) * MovementState.RUN.speedMultiplier(),
                "pos", p.position());
    }

    /** Called each AI tick before the route follower; ordinary WALK has no windup. */
    static void maintainRunGait(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (m.movement != MovementState.RUN) {
            if (m.runGaitActive || m.runTurning || p.isSprinting()) {
                if (p.isSprinting()) p.setSprinting(false);
                m.runGaitActive = false;
                m.runTurning = false;
            }
            return;
        }
        float desired = travelYaw(p);
        if (m.runTurning) {
            // A substantial retarget during windup restarts the head-turn budget.
            if (RunTurnPolicy.sharp(m.runHeading, desired)) {
                m.runHeading = desired;
                m.runTurnUntil = now + RunTurnPolicy.WINDUP_TICKS;
            }
            if (now < m.runTurnUntil) {
                p.setSprinting(false);
                p.getNavigation().setSpeedModifier(MovementState.WALK.speedMultiplier());
                return;
            }
            m.runHeading = desired;
            enableRun(p, m, level, e, now);
        } else if (m.runGaitActive && RunTurnPolicy.sharp(m.runHeading, desired)) {
            startRunWindup(p, m);
        }
    }

    static void stop(Encounter.Member m, Pillager p) {
        m.terrain.reset();
        if (!p.getNavigation().isDone()) p.getNavigation().stop();
        movement(m, p, MovementState.WALK);
    }

    static void stance(Encounter.Member m, Pillager p, boolean aiming, boolean prone) {
        if (m.prone != prone && TaczGunAdapter.setProne(p, prone)) m.prone = prone;
        if (m.aiming != aiming && TaczGunAdapter.setAiming(p, aiming)) m.aiming = aiming;
    }

    static void halt(Encounter.Member m, Pillager p) {
        OpenProne.release(p);
        stop(m, p);
        stance(m, p, false, false);
        m.forgetContact();
    }

    /** Loaded by a bystander: take short defensive walks, without seeking or shooting. */
    static void guard(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        m.terrain.tick(level, e, m, p, now, now < m.nextGuard);
        if (m.nextGuard == 0) {
            halt(m, p);
            m.nextGuard = now + 1 + m.slot * 3;
        }
        if (now < m.nextGuard) return;
        m.nextGuard = now + 70 + p.getRandom().nextInt(30);
        Vec3 point = e.anchor.add(p.getRandom().nextInt(9) - 4, 0, p.getRandom().nextInt(9) - 4);
        move(level, e, m, p, point, false);
    }
}
