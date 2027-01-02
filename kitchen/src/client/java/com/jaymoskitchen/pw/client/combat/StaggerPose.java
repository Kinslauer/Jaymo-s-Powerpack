package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.power.web.FirstPersonCompat;
import com.jaymoskitchen.pw.combat.Poise;
import com.jaymoskitchen.pw.combat.Stagger;
import net.minecraft.client.model.HumanoidModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * A body staggered by a hard blow ({@link Stagger#REEL}) reels: it is knocked back onto its heels and twisted away from the
 * side the blow came from, and on anything with a head and arms the head snaps back and the arms fly out for balance; it
 * holds a moment, then finds its feet again. Set from the reel's progress, so applying it twice changes nothing.
 */
public final class StaggerPose {
	/** The reel's progress (0-1) and which side the blow came from (0 unknown, 1 left, 2 right). */
	public record Reeling(float p, int side) {
	}

	public static final RenderStateDataKey<Reeling> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:stagger_reel");

	/** How far the body tips back, twists and rolls away from the blow (degrees). */
	private static final float TIP = 18.0F, TWIST = 12.0F, ROLL = 10.0F;
	/** How far the head snaps back and tilts, and the arms fly up and out (radians). */
	private static final float HEAD_SNAP = 0.6F, HEAD_TILT = 0.35F, ARM_LIFT = 0.8F, ARM_OUT = 0.9F;

	private static final RenderStateDataKey<Poise.Posture> STRAIN = RenderStateDataKey.create(() -> "jaymoskitchen:posture_strain");

	private StaggerPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (com.jaymoskitchen.client.ragdoll.BalanceClient.on(entity)) {
			// shoved, it catches its balance instead of reeling in place: one or the other tips the body, never both
			state.setData(STRAIN, null);
			state.setData(KEY, null);
			return;
		}
		// Read the already synced posture once for all layers. The broken pose owns the collapse.
		Poise.Posture posture = entity.getAttached(Poise.POSTURE);
		float fill = posture == null ? 0.0F : posture.fill();
		state.setData(STRAIN, fill > 0.25F && fill < 1.0F && !entity.isSleeping() && !entity.isPassenger()
			&& !entity.isSwimming() && !entity.isFallFlying() && !entity.isSwinging() && !entity.isUsingItem()
			? posture : null);
		Stagger.Reel reel = entity.getAttached(Stagger.REEL);
		if (reel == null || reel.ticks() <= 0) {
			state.setData(KEY, null);
			return;
		}
		float p = (entity.level().getGameTime() - reel.start() + partialTicks) / reel.ticks();
		state.setData(KEY, p >= 0.0F && p < 1.0F ? new Reeling(p, reel.side()) : null);
	}

	/** In fast, held, eased out. */
	private static float weight(float p) {
		float e = p < 0.15F ? p / 0.15F : p < 0.5F ? 1.0F : 1.0F - (p - 0.5F) / 0.5F;
		return e * e * (3.0F - 2.0F * e);
	}

	/** Away from the blow: -1 if it came from the left, 1 from the right, 0 from nowhere known. */
	private static int away(int side) {
		return side == 1 ? -1 : side == 2 ? 1 : 0;
	}

	/** After the body has been turned to face its way: tipped back onto its heels and twisted, about its feet. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		Reeling reeling = state.getData(KEY);
		if (reeling == null || state.deathTime > 0.0F) {
			return;
		}
		float e = weight(reeling.p());
		int away = away(reeling.side());
		poseStack.rotateDegrees(Axis.XP, TIP * e);
		poseStack.rotateDegrees(Axis.YP, away * TWIST * e);
		poseStack.rotateDegrees(Axis.ZP, away * ROLL * e);
	}

	/** After the model animates: the head snaps back, the arms fly out. */
	public static void applyModel(Model<?> model, Object state) {
		if (com.jaymoskitchen.client.ragdoll.PackRig.of(model)) {
			// a resource pack's own rig (Fresh Animations' golem, wolf...): its parts aren't vanilla's, EMF animates it
			return;
		}
		if (!(state instanceof LivingEntityRenderState living)) {
			return;
		}
		Reeling reeling = living.getData(KEY);
		if (reeling == null) {
			Poise.Posture posture = living.getData(STRAIN);
			if (posture != null && living.deathTime <= 0.0F && model instanceof HumanoidModel<?> h
				&& !FirstPersonCompat.isCameraBody(living)) {
				float strain = (posture.fill() - 0.25F) / 0.75F;
				float weight = strain * strain * (3.0F - 2.0F * strain);
				h.body.xRot += 0.16F * weight;
				h.head.xRot += 0.12F * weight;
				h.leftArm.y += 1.3F * weight;
				h.rightArm.y += 1.3F * weight;
			}
			return;
		}
		ModelPart root = model.root();
		ModelPart head = part(root, "head");
		ModelPart right = part(root, "right_arm");
		ModelPart left = part(root, "left_arm");
		if (head == null) {
			return;
		}
		float e = weight(reeling.p());
		int away = away(reeling.side());
		head.xRot -= HEAD_SNAP * e;
		head.zRot += away * HEAD_TILT * e;
		if (right != null) {
			right.xRot -= ARM_LIFT * e;
			right.zRot += ARM_OUT * e;
		}
		if (left != null) {
			left.xRot -= ARM_LIFT * e;
			left.zRot -= ARM_OUT * e;
		}
	}

	/** A part on the root, or on its body. */
	private static @Nullable ModelPart part(ModelPart root, String name) {
		if (root.hasChild(name)) {
			return root.getChild(name);
		}
		if (root.hasChild("body")) {
			ModelPart body = root.getChild("body");
			if (body.hasChild(name)) {
				return body.getChild(name);
			}
		}
		return null;
	}
}
