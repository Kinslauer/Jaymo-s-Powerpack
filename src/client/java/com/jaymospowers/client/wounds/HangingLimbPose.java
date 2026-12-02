package com.jaymospowers.client.wounds;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.HangingLimbs;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * A limb hanging by a strip ({@link HangingLimbs}), drawn so: an arm hangs straight down from the shoulder, a little
 * stretched and loose, swinging as the body moves; a leg trails limp behind, dragged. Laid last over every other pose of
 * the arm or leg, since a limb cut nearly through does nothing it's told.
 */
public final class HangingLimbPose {
	/** How far the strip lets the limb sag from its joint (model pixels). */
	static final float SAG = 1.2F;
	/** The swing of a hanging arm: as much as this (radians), with the walk and with the body's turn. */
	static final float SWING = 0.35F;
	/** A hanging leg trails back this far (radians) and turns out this much. */
	static final float TRAIL = 0.45F, TURN_OUT = 0.25F;

	public static final RenderStateDataKey<Hang> KEY = RenderStateDataKey.create(() -> "jaymospowers:hanging_limbs");

	public record Hang(int mask, float time, float walk) {
	}

	private HangingLimbPose() {
	}

	/** From the living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer mask = entity.getAttached(HangingLimbs.HANGING);
		int hanging = mask == null ? 0 : mask & ~Dismember.missing(entity);
		state.setData(KEY, hanging == 0 ? null : new Hang(hanging, entity.tickCount + partialTicks, state.walkAnimationSpeed));
	}

	/** Right after a model animates, after every other pose. */
	public static void applyModel(Model<?> m, Object s) {
		if (!(m instanceof HumanoidModel<?> h) || !(s instanceof LivingEntityRenderState state)) {
			return;
		}
		Hang hang = state.getData(KEY);
		if (hang == null || state.deathTime > 0.0F) {
			return;
		}
		float t = hang.time();
		float swing = Mth.sin(t * 0.25F) * 0.08F + Mth.sin(state.walkAnimationPos * 0.6662F) * SWING * Math.min(1.0F, hang.walk());
		if ((hang.mask() & Dismember.RIGHT_ARM) != 0) {
			arm(h.rightArm, swing, 1.0F);
		}
		if ((hang.mask() & Dismember.LEFT_ARM) != 0) {
			arm(h.leftArm, -swing, -1.0F);
		}
		if ((hang.mask() & Dismember.RIGHT_LEG) != 0) {
			leg(h.rightLeg, 1.0F);
		}
		if ((hang.mask() & Dismember.LEFT_LEG) != 0) {
			leg(h.leftLeg, -1.0F);
		}
	}

	private static void arm(ModelPart arm, float swing, float side) {
		arm.xRot = swing;
		arm.yRot = 0.0F;
		arm.zRot = side * 0.06F;
		arm.y += SAG;
	}

	private static void leg(ModelPart leg, float side) {
		leg.xRot = TRAIL;
		leg.yRot = side * TURN_OUT;
		leg.zRot = side * 0.05F;
		leg.y += SAG * 0.5F;
	}
}
