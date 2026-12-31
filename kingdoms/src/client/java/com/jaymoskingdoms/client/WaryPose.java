package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.stealth.Wariness;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Andy's stealth pick u3 (2026-12-17): read a person by their body language ({@link Wariness}). Something off, they stand
 * with the head cocked to one side, listening; looking for you, they hold their weapon (the main hand) half up as they go.
 * Laid over the model right after it's posed, like the other poses here; the head on any model with one, the arm on a
 * humanoid's.
 */
public final class WaryPose {
	/** This frame's {state, age in ticks, side} on its render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:wary");
	/** The head's cock (radians), and how far the weapon arm comes up (radians, forward). */
	static final float TILT = 0.28F, ARM_UP = 0.55F;

	private WaryPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer wary = entity.getAttached(Wariness.POSE);
		state.setData(KEY, wary == null || wary == Wariness.NONE ? null
			: new float[] {wary, entity.tickCount + partialTicks, (entity.getId() & 1) == 0 ? 1.0F : -1.0F});
	}

	/** Right after a model was posed for this state (the body, and each armour piece). */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || living.deathTime > 0.0F) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null) {
			return;
		}
		if ((int) data[0] == Wariness.WARY && model instanceof HeadedModel headed) {
			// the head cocked, listening, with a slow small turn as they try to place it
			headed.getHead().zRot += data[2] * TILT;
			headed.getHead().yRot += Mth.sin(data[1] * 0.08F) * 0.12F;
		}
		if ((int) data[0] == Wariness.LOOKING && model instanceof HumanoidModel<?> m) {
			// weapon half up, held before them
			boolean left = living instanceof net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed
				&& armed.mainArm == net.minecraft.world.entity.HumanoidArm.LEFT;
			var arm = left ? m.leftArm : m.rightArm;
			arm.xRot = arm.xRot * 0.3F - ARM_UP;
		}
	}
}
