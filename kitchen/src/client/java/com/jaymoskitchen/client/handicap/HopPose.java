package com.jaymoskitchen.client.handicap;

import com.jaymoskitchen.handicap.MobHandicaps;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Andy's Limb by Limb pick (2026-12-21), "Mobs hop and crawl too": a mob on one leg ({@link MobHandicaps#HOPPING}) is drawn
 * hopping on it, a hop a stride, its leg kept under it, bobbing as high as it goes fast and not at all standing still. Its
 * speed is the server's (half); this is only the look. Our own code: Limb by Limb draws no mob's hop.
 */
public final class HopPose {
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:hop");

	/** The walk cycle's own frequency (vanilla's leg swing), so a hop comes with each stride. */
	static final float STRIDE = 0.6662F;
	/** How high a hop goes at full pace, as a share of the body's height. */
	static final float HEIGHT = 0.12F;
	/** How fast it must be going (walk speed) for a full hop. */
	static final float FULL_SPEED = 0.35F;
	/** The leg kept under the body (radians forward). */
	static final float LEG_TUCK = 0.12F;

	private HopPose() {
	}

	/** From the render state's extraction: how much it hops (null when it doesn't). */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (!entity.hasAttached(MobHandicaps.HOPPING) || com.jaymoskitchen.archery.LegShots.isCrawling(entity)) {
			// (down on the ground from a leg shot: it crawls, CrawlPose)
			state.setData(KEY, null);
			return;
		}
		float amount = Math.min(1.0F, state.walkAnimationSpeed / FULL_SPEED);
		state.setData(KEY, amount > 0.01F ? amount : null);
	}

	/** After the body's been turned: up off the ground on each hop. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Float amount = state.getData(KEY);
		if (amount == null) {
			return;
		}
		float height = state.boundingBoxHeight / Math.max(entityScale, 0.01F);
		poseStack.translate(0.0F, Math.abs(Mth.sin(state.walkAnimationPos * STRIDE)) * HEIGHT * height * amount, 0.0F);
	}

	/** After the model animates: the leg left stays under it instead of striding. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		Float amount = living.getData(KEY);
		if (amount == null) {
			return;
		}
		humanoid.rightLeg.xRot = Mth.lerp(amount, humanoid.rightLeg.xRot, LEG_TUCK);
		humanoid.leftLeg.xRot = Mth.lerp(amount, humanoid.leftLeg.xRot, LEG_TUCK);
	}
}
