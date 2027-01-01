package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.google.common.collect.MapMaker;
import com.tacz.guns.api.item.IGun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;

import static com.example.tacztactical.runtime.OpenPronePolicy.*;

/** Physical rest posture, independent of TaCZ's SWIMMING crawl used by the peek controller. */
public final class OpenProne {
    // Weak identity keys: client and integrated-server entities may share BOTH numeric ID and UUID.
    private static final Map<Pillager, Rest> REST = new MapMaker().weakKeys().makeMap();
    private static final class Rest {
        long last = -1;
        int ticks;
        boolean low;
    }

    private OpenProne() {}

    public static void register(IEventBus bus) {
        bus.addListener(OpenProne::size);
        bus.addListener(OpenProne::expired);
        bus.addListener(OpenProne::leave);
    }

    public static boolean active(Pillager p) {
        Rest rest = REST.get(p);
        return rest != null && rest.low && p.getPose() == Pose.STANDING;
    }

    private static void size(EntityEvent.Size event) {
        if (event.getPose() == Pose.STANDING && event.getEntity() instanceof Pillager p && active(p)) {
            event.setNewSize(lower(event.getNewSize(), p.getScale()));
        }
    }

    static EntityDimensions lower(EntityDimensions normal, float scale) {
        return EntityDimensions.scalable(normal.width(), HEIGHT * scale).withEyeHeight(EYES * scale);
    }

    private static boolean free(Encounter e, Encounter.Member m, Pillager p) {
        boolean assigned = m.peek != null || m.terrain.stepping() || e.shortRange.forwardAssigned(m, p.level().getGameTime())
                || e.arena && (e.phase.sortie(m.id) != null || e.conflict.evacuating(m.id));
        Intent intent = m.needsDraw && !e.waiting() && !e.paused() ? Intent.OTHER
                : m.aiming ? Intent.AIM : Intent.STANDBY;
        return candidate(e.environment.kind(), intent, assigned, p.onGround(),
                p.isSprinting() || m.movement != MovementState.WALK, p.getNavigation().isDone(),
                p.getDeltaMovement().horizontalDistanceSqr()) && p.isAlive() && !m.prone
                && p.getPose() == Pose.STANDING && !p.isPassenger() && !p.isVehicle() && !p.onClimbable()
                && !p.isSwimming() && !p.isInWaterOrBubble() && !p.isInLava() && p.getDeltaMovement().y <= 0
                && IGun.getIGunOrNull(p.getMainHandItem()) != null;
    }

    // OPEN is only a battlefield sample (and the natural encounter default). Check the actual feet.
    private static boolean clear(ServerLevel level, Encounter.Member m, Pillager p, long now) {
        BlockPos feet = p.blockPosition();
        if (Math.abs(p.getY() - feet.getY()) > .001 || !level.canSeeSky(feet)) return false;
        float scale = p.getScale();
        double radius = Math.max(1.6, 1.15 * scale);
        AABB space = new AABB(p.getX() - radius, p.getY(), p.getZ() - radius,
                p.getX() + radius, p.getY() + p.getDimensions(Pose.STANDING).height(), p.getZ() + radius);
        if (!level.hasChunksAt(BlockPos.containing(space.minX, space.minY, space.minZ),
                BlockPos.containing(space.maxX, space.maxY, space.maxZ))) return false;
        boolean floor = true;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, -1, 1))) {
            if (!level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) { floor = false; break; }
        }
        // A low muzzle blocked by terrain must not sacrifice a legal standing shot. Never invent LOS.
        boolean line = m.sight == null || now - m.sightAt > 10 || level.clip(new ClipContext(
                p.position().add(0, EYES * scale, 0), m.sight, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
        return safe(true, floor, level.noCollision(p, space) && !level.containsAnyLiquid(space), line);
    }

    /** Before any fire path: range, muzzle, sight and friendly-fire tests all see the real eye. */
    static void prepare(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!free(e, m, p)) { release(p); return; }
        Rest rest = REST.computeIfAbsent(p, ignored -> new Rest());
        rest.ticks = settled(rest.ticks, now - rest.last, true);
        rest.last = now;
        boolean low = rest.ticks == SETTLE_TICKS && clear(level, m, p, now)
                && !m.terrain.front.exposed(level, e, m, p, now);
        if (low != rest.low) {
            rest.low = low;
            p.refreshDimensions();
            TacticalTrace.log(level, e, m, "OPEN_PRONE", "active", low, "height", p.getBbHeight(),
                    "eyes", p.getEyeHeight(), "aim", m.aiming, "pos", p.position());
        }
    }

    /** A route or peek can be assigned inside the brain tick. Undo before motion and animation. */
    static void finish(Encounter e, Encounter.Member m, Pillager p) {
        if (REST.containsKey(p) && !free(e, m, p)) release(p);
    }

    static void release(Pillager p) {
        Rest old = REST.remove(p);
        if (old != null && old.low && !p.isRemoved()) p.refreshDimensions();
    }

    /** Only the authenticated, version-checked server animation stream drives the client copy. */
    public static void mirror(Pillager p, boolean prone) {
        if (!p.level().isClientSide()) return;
        if (!prone) { release(p); return; }
        Rest rest = REST.computeIfAbsent(p, ignored -> new Rest());
        rest.last = p.level().getGameTime();
        if (!rest.low) {
            rest.low = true;
            p.refreshDimensions(); // Size ignores TaCZ SWIMMING and all other owned poses.
        }
    }

    private static void expired(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Pillager p)) return;
        Rest rest = REST.get(p);
        if (rest == null) return;
        long age = p.level().getGameTime() - rest.last;
        if (!p.isAlive() || age < 0 || age > (p.level().isClientSide() ? 30 : 1)) release(p);
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof Pillager p) release(p);
    }
}
