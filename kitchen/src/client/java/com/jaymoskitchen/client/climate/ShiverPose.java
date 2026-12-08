package com.jaymoskitchen.client.climate;

import com.jaymoskitchen.climate.Shivering;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * Someone shivering ({@link Shivering}), seen by everyone: their arms draw in to the body and tremble, and their shoulders
 * quiver up and down; a hard shiver more than a light one. Set on a player's render state by {@code AvatarRendererMixin}
 * ({@link #KEY}); applied (to their body and their armour alike) after the model animates.
 */
public final class ShiverPose {
	/** How hard they shiver: {@link Shivering#LIGHT} or {@link Shivering#HARD}; absent or 0 for none. */
	public static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:shiver");
	/** The arms' tremble (radians) and how far they draw in to the body (radians), at a hard shiver. */
	static final float ARM_TREMBLE = 0.05F, ARM_IN = 0.08F;
	/** The shoulders' quiver up and down (model pixels), at a hard shiver. */
	static final float SHOULDER = 0.35F;
	/** How fast the tremble shakes (radians a tick). */
	static final float RATE = 2.3F;
	/** A light shiver is this share of a hard one. */
	static final float LIGHT = 0.45F;

	private ShiverPose() {
	}

	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		Integer shiver = avatar.getData(KEY);
		if (shiver == null || shiver <= Shivering.NONE) {
			return;
		}
		float k = shiver >= Shivering.HARD ? 1.0F : LIGHT;
		// each body shakes out of step with the next
		float t = avatar.ageInTicks + Math.floorMod(avatar.id, 37) * 0.61F;
		float shake = Mth.sin(t * RATE) * 0.7F + Mth.sin(t * RATE * 1.6F + 0.9F) * 0.3F;
		float quiver = Mth.sin(t * RATE * 1.3F + 2.1F);
		humanoid.rightArm.xRot += shake * ARM_TREMBLE * k;
		humanoid.leftArm.xRot -= shake * ARM_TREMBLE * k;
		// in to the body (the right arm's outward turn is positive, the left's negative)
		humanoid.rightArm.zRot -= ARM_IN * k;
		humanoid.leftArm.zRot += ARM_IN * k;
		humanoid.rightArm.y += quiver * SHOULDER * k;
		humanoid.leftArm.y += quiver * SHOULDER * k;
	}
}
