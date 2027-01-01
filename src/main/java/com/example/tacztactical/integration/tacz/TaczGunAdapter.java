package com.example.tacztactical.integration.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.api.item.nbt.GunItemDataAccessor;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Optional;

/** Server-thread bridge for squad mobs. TaCZ owns timers, events, projectiles and damage. */
public final class TaczGunAdapter {
    private TaczGunAdapter() {}

    /** SUCCESS means the trigger was accepted, not that the projectile hit. */
    public enum Shot {
        SUCCESS, NO_AMMO, NEED_BOLT, COOL_DOWN, IS_RELOADING, IS_DRAWING, IS_BOLTING,
        IS_MELEE, IS_SPRINTING, OVERHEATED, NOT_DRAW, NOT_GUN, ID_NOT_EXIST,
        FORGE_EVENT_CANCEL, NETWORK_FAIL, UNKNOWN_FAIL, INVALID_DIRECTION, INVALID_SHOOTER
    }

    /**
     * magazine/capacity exclude the chamber. Cooldowns are TaCZ's last tick samples;
     * canFire is advisory, never a substitute for checking the result of shoot.
     * reloadRemainingMs refers to the current feeding/finishing phase, not their sum.
     * It is 0 when idle and -1 before TaCZ publishes a countdown for a new phase.
     * Weight includes attachments. Handling times are base GunData seconds, not live cooldowns.
     */
    public record State(ResourceLocation gunId, int magazine, int capacity, boolean chambered,
                        boolean reloading, boolean tacticalReload, long reloadRemainingMs,
                        long shootCooldownMs, long drawCooldownMs, boolean bolting, boolean needsBolt,
                        boolean aiming, boolean prone, boolean canFire,
                        double weightKg, double aimSeconds, double drawSeconds, double sprintSeconds,
                        boolean sprintOnlyLock) {
        // Legacy/synthetic snapshots cannot prove why a weapon is locked.
        public State(ResourceLocation gunId, int magazine, int capacity, boolean chambered,
                     boolean reloading, boolean tacticalReload, long reloadRemainingMs,
                     long shootCooldownMs, long drawCooldownMs, boolean bolting, boolean needsBolt,
                     boolean aiming, boolean prone, boolean canFire,
                     double weightKg, double aimSeconds, double drawSeconds, double sprintSeconds) {
            this(gunId, magazine, capacity, chambered, reloading, tacticalReload, reloadRemainingMs,
                    shootCooldownMs, drawCooldownMs, bolting, needsBolt, aiming, prone, canFire,
                    weightKg, aimSeconds, drawSeconds, sprintSeconds, false);
        }

        public State {
            // A malformed custom pack must not feed negative/non-finite hints into the AI.
            weightKg = validHint(weightKg);
            aimSeconds = validHint(aimSeconds);
            drawSeconds = validHint(drawSeconds);
            sprintSeconds = validHint(sprintSeconds);
        }

        private static double validHint(double value) {
            return Double.isFinite(value) && value > 0 ? value : 0;
        }

        public int loadedRounds() {
            return magazine + (chambered ? 1 : 0);
        }
    }

    private record Gun(ItemStack stack, IGun item, ResourceLocation id, GunData data, int capacity) {
        boolean chambered() {
            return data.getBolt() != Bolt.OPEN_BOLT && item.hasBulletInBarrel(stack);
        }
    }

    private static IGunOperator operator(Mob mob) {
        if (mob == null || !(mob.level() instanceof ServerLevel) || !mob.isAlive()
                || !(mob instanceof IGunOperator)) return null;
        return IGunOperator.fromLivingEntity(mob);
    }

    // TaCZ only executes shot/reload logic on AbstractGunItem. Inventory-fed weapons
    // have no reload window, so they are deliberately outside this adapter's contract.
    private static Gun resolve(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof AbstractGunItem item)) return null;
        ResourceLocation id = item.getGunId(stack);
        var index = TimelessAPI.getCommonGunIndex(id).orElse(null);
        if (index == null || item.useInventoryAmmo(stack)) return null;
        GunData data = index.getGunData();
        int capacity = AttachmentDataUtils.getAmmoCountWithAttachment(stack, data);
        return capacity > 0 ? new Gun(stack, item, id, data, capacity) : null;
    }

    /** Build a new spawn loadout, never use this to reload or to restore a saved mob. */
    public static ItemStack createLoadedGun(ResourceLocation id) {
        if (id == null) return ItemStack.EMPTY;
        var index = TimelessAPI.getCommonGunIndex(id).orElse(null);
        if (index == null) return ItemStack.EMPTY;
        GunData data = index.getGunData();
        var modes = data.getFireModeSet();
        if (modes == null || modes.isEmpty()) return ItemStack.EMPTY;
        FireMode mode = modes.stream().filter(m -> m != null && m != FireMode.UNKNOWN).findFirst().orElse(null);
        if (mode == null) return ItemStack.EMPTY;
        ItemStack stack = GunItemBuilder.create().setId(id).setFireMode(mode).build();
        Gun gun = resolve(stack);
        if (gun == null) return ItemStack.EMPTY;
        // One load in total; do not grant an extra round when pre-chambering.
        boolean chamber = data.getBolt() != Bolt.OPEN_BOLT;
        gun.item.setCurrentAmmoCount(stack, gun.capacity - (chamber ? 1 : 0));
        gun.item.setBulletInBarrel(stack, chamber);
        return stack;
    }

    /** Equip one AI-owned copy, preserving its ammunition and attachments. Invalid input leaves the hand alone. */
    public static boolean equip(Mob mob, ItemStack template) {
        IGunOperator op = operator(mob);
        if (op == null || resolve(template) == null) return false;
        mob.setItemSlot(EquipmentSlot.MAINHAND, template.copyWithCount(1));
        return draw(mob);
    }

    /** Call once on restore or main-hand replacement. TaCZ draw already initializes its shooter data. */
    public static boolean draw(Mob mob) {
        IGunOperator op = operator(mob);
        if (op == null) return false;
        ItemStack stack = mob.getMainHandItem();
        Gun gun = resolve(stack);
        if (gun == null) return false;
        // Never drop a working copy containing the AI's virtual reserve. Award independent loot instead.
        mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
        op.crawl(false);
        // An external slot swap must not redirect an in-flight reload into a different weapon.
        op.draw(() -> mob.getMainHandItem() == stack ? stack : ItemStack.EMPTY);
        return drawn(op, gun);
    }

    private static boolean drawn(IGunOperator op, Gun gun) {
        var holder = op.getDataHolder();
        // GunScriptGuard also checks the ID recorded on draw: a stack can be edited in place.
        return gun.id.equals(holder.currentGunId) && holder.currentGunItem != null
                && holder.currentGunItem.get() == gun.stack;
    }

    /** Empty for a non-server mob, missing gun pack, or unsupported weapon. */
    public static Optional<State> snapshot(Mob mob) {
        IGunOperator op = operator(mob);
        if (op == null) return Optional.empty();
        Gun gun = resolve(mob.getMainHandItem());
        if (gun == null) return Optional.empty();
        var holder = op.getDataHolder();
        int magazine = Math.max(0, gun.item.getCurrentAmmoCount(gun.stack));
        boolean chambered = gun.chambered();
        boolean needsBolt = !chambered && magazine > 0 && gun.data.getBolt() == Bolt.MANUAL_ACTION;
        // Read the server state immediately, including within the tick that started a reload.
        var phase = holder.reloadStateType;
        ReloadState synced = op.getSynReloadState();
        long remaining = !phase.isReloading() ? 0 : synced.getStateType() == phase ? synced.getCountDown() : -1;
        long shootCd = op.getSynShootCoolDown();
        long drawCd = op.getSynDrawCoolDown();
        boolean otherwiseReady = drawn(op, gun) && !holder.gunScriptFailed && !phase.isReloading() && shootCd == 0 && drawCd == 0
                && !holder.isBolting && !needsBolt
                && (magazine > 0 || chambered) && !(gun.data.hasHeatData() && gun.item.isOverheatLocked(gun.stack));
        boolean ready = otherwiseReady && !mob.isSprinting() && holder.sprintTimeS <= 0;
        boolean sprintOnlyLock = otherwiseReady && (mob.isSprinting() || holder.sprintTimeS > 0);
        return Optional.of(new State(gun.id, magazine, gun.capacity, chambered, phase.isReloading(),
                phase.isReloadingTactical(), remaining, shootCd, drawCd, holder.isBolting, needsBolt,
                holder.isAiming, holder.isCrawling, ready,
                AttachmentDataUtils.getWightWithAttachment(gun.stack, gun.data),
                gun.data.getAimTime(), gun.data.getDrawTime(), gun.data.getSprintTime(), sprintOnlyLock));
    }

    /** Read-only companion to snapshot. A cooldown alone does not rule out a concurrent script,
     * heat, draw or sprint lock. The caller separately checks ammo, reload, bolt and cooldowns. */
    public static boolean unlocked(Mob mob) {
        IGunOperator op = operator(mob);
        if (op == null) return false;
        Gun gun = resolve(mob.getMainHandItem());
        if (gun == null || !drawn(op, gun)) return false;
        var holder = op.getDataHolder();
        return !holder.gunScriptFailed && !mob.isSprinting() && holder.sprintTimeS <= 0
                && gun.item.getCurrentAmmoCount(gun.stack) >= 0
                && !(gun.data.hasHeatData() && gun.item.isOverheatLocked(gun.stack));
    }

    /** Angles are in Minecraft degrees, yaw then pitch. TaCZ takes the suppliers in reverse order. */
    public static Shot shoot(Mob mob, float yaw, float pitch) {
        IGunOperator op = operator(mob);
        if (op == null) return Shot.INVALID_SHOOTER;
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90) return Shot.INVALID_DIRECTION;
        ItemStack stack = mob.getMainHandItem();
        if (!(stack.getItem() instanceof IGun)) return Shot.NOT_GUN;
        Gun gun = resolve(stack);
        if (gun == null) return Shot.ID_NOT_EXIST;
        if (!drawn(op, gun)) return Shot.NOT_DRAW;
        if (mob.isSprinting()) return Shot.IS_SPRINTING;
        // Map the pinned API's result without exporting TaCZ types to AI callers.
        return Shot.valueOf(op.shoot(() -> pitch, () -> yaw).name());
    }

    /** The request flag alone does not select AIM. Check the same classifier as the gun script. */
    public record Ads(boolean aiming, float progress, boolean aimSpread) {
        public boolean ready() { return aiming && progress == 1F && aimSpread; }
    }

    public static Ads ads(Mob mob) {
        IGunOperator op = operator(mob);
        if (op == null) return new Ads(false, 0, false);
        return new Ads(op.getDataHolder().isAiming, op.getSynAimingProgress(),
                com.tacz.guns.resource.pojo.data.gun.InaccuracyType.getInaccuracyType(mob).isAim());
    }

    public static boolean setAiming(Mob mob, boolean aiming) {
        IGunOperator op = operator(mob);
        if (op == null || (aiming && !hasDrawnGun(mob, op))) return false;
        op.aim(aiming);
        return op.getDataHolder().isAiming == aiming;
    }

    public static boolean setProne(Mob mob, boolean prone) {
        IGunOperator op = operator(mob);
        if (op == null || (prone && !hasDrawnGun(mob, op))) return false;
        op.crawl(prone);
        return op.getDataHolder().isCrawling == prone;
    }

    private static boolean hasDrawnGun(Mob mob, IGunOperator op) {
        Gun gun = resolve(mob.getMainHandItem());
        return gun != null && drawn(op, gun);
    }

    public static boolean bolt(Mob mob) {
        IGunOperator op = operator(mob);
        if (op == null || !hasDrawnGun(mob, op) || op.getDataHolder().isBolting) return false;
        op.bolt();
        return op.getDataHolder().isBolting;
    }

    /** TaCZ chooses empty vs tactical reload based on the magazine and chamber. */
    public static boolean requestReload(Mob mob) {
        return reload(mob, false);
    }

    /** Reject an empty weapon instead of silently starting a slower empty reload. */
    public static boolean requestTacticalReload(Mob mob) {
        return reload(mob, true);
    }

    private static boolean reload(Mob mob, boolean tacticalOnly) {
        IGunOperator op = operator(mob);
        if (op == null || op.getDataHolder().reloadStateType.isReloading() || op.getDataHolder().isBolting) return false;
        Gun gun = resolve(mob.getMainHandItem());
        if (gun == null || !drawn(op, gun) || op.getDataHolder().gunScriptFailed) return false;
        int magazine = Math.max(0, gun.item.getCurrentAmmoCount(gun.stack));
        if (magazine >= gun.capacity || (tacticalOnly && magazine == 0 && !gun.chambered())) return false;

        // Ordinary mobs have no stock of matching inventory ammo. Stage only the missing rounds
        // as TaCZ dummy reserve, never an infinite stack or a direct magazine refill. TaCZ owns
        // the reload event, cancellation, feeding, chambering, animation and finishing phase.
        var reloadData = gun.data.getReloadData();
        int required = reloadData.getType() == FeedType.FUEL ? 1 : gun.capacity - magazine;
        int previous = gun.item.getDummyAmmoAmount(gun.stack);
        boolean supply = !reloadData.isInfinite() && previous < required;
        boolean hadReserve = gun.item.useDummyAmmo(gun.stack);
        if (supply) gun.item.setDummyAmmoAmount(gun.stack, required);
        boolean started = false;
        try {
            op.reload();
            started = op.getDataHolder().reloadStateType.isReloading() && drawn(op, gun);
            return started;
        } finally {
            if (supply && !started && gun.item.getDummyAmmoAmount(gun.stack) == required) {
                // A zero DummyAmmo tag still enables dummy mode. Undo only our own change.
                if (hadReserve) {
                    gun.item.setDummyAmmoAmount(gun.stack, previous);
                } else {
                    gun.stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY,
                            data -> data.update(tag -> tag.remove(GunItemDataAccessor.GUN_DUMMY_AMMO)));
                }
            }
        }
    }
}
