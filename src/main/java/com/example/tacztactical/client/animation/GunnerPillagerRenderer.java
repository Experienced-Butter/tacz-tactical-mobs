package com.example.tacztactical.client.animation;

import com.example.tacztactical.integration.animation.GunnerAnimation.Pose;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.PillagerRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.monster.Pillager;

import java.util.Objects;

/** Client only. Registered by ClientAnimationStore. Retains the vanilla texture and item-in-hand layer. */
public final class GunnerPillagerRenderer extends PillagerRenderer {
    @FunctionalInterface
    public interface PoseLookup {
        /** Return null for unmanaged/non-gun entities, Pose.HOLD for a managed gunner awaiting sync. */
        Pose lookup(Pillager entity, float partialTick);
    }

    private final PoseLookup poses;
    private final GunnerModel gunner;
    private final IllagerModel<Pillager> vanilla;

    public GunnerPillagerRenderer(EntityRendererProvider.Context context, PoseLookup poses) {
        super(context);
        this.poses = Objects.requireNonNull(poses);
        this.vanilla = model;
        this.gunner = new GunnerModel(context.bakeLayer(ModelLayers.PILLAGER));
    }

    @Override
    public void render(Pillager entity, float yaw, float partialTick, PoseStack stack,
                       MultiBufferSource buffers, int light) {
        IllagerModel<Pillager> previous = model;
        // Avoid touching either the vanilla skeleton or an active gunner during nested rendering.
        Pose pose = previous == vanilla && entity.isAlive() && !entity.isPassenger() && !entity.isSwimming()
                ? poses.lookup(entity, partialTick) : null;
        try {
            model = pose == null ? vanilla : gunner;
            if (pose != null) gunner.pose = pose;
            super.render(entity, yaw, partialTick, stack, buffers, light);
        } finally {
            // Keep the posed model installed through ItemInHandLayer.translateToHand, even on the last shot.
            model = previous;
            if (pose != null) gunner.pose = Pose.HOLD;
        }
    }

    private static final class GunnerModel extends IllagerModel<Pillager> {
        private final ModelPart body, head, crossed, left, right, leftLeg, rightLeg;
        private Pose pose = Pose.HOLD;

        GunnerModel(ModelPart root) {
            super(root);
            body = root.getChild("body");
            head = getHead();
            crossed = root.getChild("arms");
            left = root.getChild("left_arm");
            right = root.getChild("right_arm");
            leftLeg = root.getChild("left_leg");
            rightLeg = root.getChild("right_leg");
        }

        @Override
        public void setupAnim(Pillager entity, float walk, float speed, float age, float yaw, float pitch) {
            // Vanilla setup does not reset all positions. This second, private skeleton is reused.
            body.resetPose();
            head.resetPose();
            left.resetPose();
            right.resetPose();
            leftLeg.resetPose();
            rightLeg.resetPose();
            super.setupAnim(entity, walk, speed, age, yaw, pitch);
            crossed.visible = false;
            left.visible = right.visible = true;

            // Local model coordinates: +Y down; the right shoulder is at negative X.
            float shift = -pose.lean() * (pose.prone() ? 1.1f : 1.8f);
            float drop = pose.prone() ? 18.5f - pose.exposure() : 1.6f * pose.crouch();
            float depth = pose.prone() ? -10f : -1.4f * pose.exposure();
            body.setPos(shift, drop, depth);
            body.xRot = pose.prone() ? 1.52f : 0.12f * pose.exposure();
            body.zRot = pose.prone() ? 0 : pose.lean() * 0.14f;
            head.setPos(shift, drop, depth + 0.35f * pose.recoil());
            head.zRot = pose.lean() * 0.08f;
            if (pose.prone()) {
                leftLeg.y = rightLeg.y = drop + 0.6f;
                leftLeg.z = rightLeg.z = depth + 12;
                leftLeg.xRot = rightLeg.xRot = 1.54f;
            }
            boolean rightHanded = entity.getMainArm() == HumanoidArm.RIGHT;
            arm(right, -1, rightHanded, shift, drop, depth);
            arm(left, 1, !rightHanded, shift, drop, depth);
        }

        private void arm(ModelPart arm, int sign, boolean trigger, float shift, float drop, float depth) {
            arm.x += shift;
            arm.y = drop + (pose.prone() ? 0.5f : 2);
            arm.z = depth + 0.6f * pose.recoil();
            float hold = pose.prone() ? -1.48f : -1.12f;
            arm.xRot = head.xRot + hold + (-1.57f - hold) * pose.aim() - 0.14f * pose.recoil()
                    + (trigger ? 0.16f : 0.39f) * pose.reload();
            arm.yRot = head.yRot + sign * (trigger ? 0.24f : 0.63f);
            arm.zRot = head.zRot + sign * (trigger ? 0.05f : 0.15f + 0.32f * pose.reload());
        }
    }
}
