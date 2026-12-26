package com.jaymoskitchen.pw.client.fishing;

import com.jaymoskitchen.pw.fishing.life.FishMind;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/**
 * A fish is drawn at its slant: nose up at the top of the water, nose down on the bed, along its arc in a leap (the game draws every
 * fish level, and one in the air flopping on its side as if it were on land).
 */
public final class FishLean {
	/** A slant this small isn't drawn (degrees). */
	private static final float LEAST = 0.5F;
	/** The kinds seen so far that are fish. */
	private static final Set<EntityType<?>> FISH = new HashSet<>();

	private FishLean() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (Math.abs(state.xRot) <= LEAST || !FishMind.lives(entity)) {
			return;
		}
		FISH.add(entity.getType());
		if (!state.isInWater && !entity.onGround()) {
			// in the air on a leap, not flopping on the bank
			state.isInWater = true;
		}
	}

	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		if (Math.abs(state.xRot) <= LEAST || !state.isInWater || entityScale <= 0.0F || !FISH.contains(state.entityType)) {
			return;
		}
		float middle = state.boundingBoxHeight * 0.5F / entityScale;
		poseStack.translate(0.0F, middle, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -state.xRot);
		poseStack.translate(0.0F, -middle, 0.0F);
	}
}
