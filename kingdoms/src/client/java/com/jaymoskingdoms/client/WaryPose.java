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
	/** This frame's {how far the head is cocked, age in ticks, side, how far the arm is up} on its render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:wary");
	/** The head's cock (radians), and how far the weapon arm comes up (radians, forward). */
	static final float TILT = 0.28F, ARM_UP = 0.55F;
	/** The ticks either takes to come and to go: what they are told changes from one tick to the next, and the arm would jump with it. */
	static final float EASE = 6.0F;
	/** How far along each is (the head's, the arm's) and when that was (age in ticks), by who has or lately had one. */
	private static final java.util.Map<LivingEntity, float[]> EASED = new java.util.WeakHashMap<>();

	private WaryPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer wary = entity.getAttached(Wariness.POSE);
		float[] eased = EASED.get(entity);
		if (eased == null) {
			if (wary == null || wary == Wariness.NONE) {
				state.setData(KEY, null);
				return;
			}
			EASED.put(entity, eased = new float[] {0.0F, entity.tickCount + partialTicks, (entity.getId() & 1) == 0 ? 1.0F : -1.0F, 0.0F});
		}
		float age = entity.tickCount + partialTicks, by = Mth.clamp((age - eased[1]) / EASE, 0.0F, 1.0F);
		eased[1] = age;
		eased[0] = Mth.clamp(eased[0] + (wary != null && wary == Wariness.WARY ? by : -by), 0.0F, 1.0F);
		eased[3] = Mth.clamp(eased[3] + (wary != null && wary == Wariness.LOOKING ? by : -by), 0.0F, 1.0F);
		if (eased[0] <= 0.0F && eased[3] <= 0.0F && (wary == null || wary == Wariness.NONE)) {
			EASED.remove(entity);
			eased = null;
		}
		state.setData(KEY, eased);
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
		if (data[0] > 0.0F && model instanceof HeadedModel headed) {
			// the head cocked, listening, with a slow small turn as they try to place it
			headed.getHead().zRot += data[2] * TILT * data[0];
			headed.getHead().yRot += Mth.sin(data[1] * 0.08F) * 0.12F * data[0];
		}
		if (data[3] > 0.0F && model instanceof HumanoidModel<?> m) {
			// weapon half up, held before them
			boolean left = living instanceof net.minecraft.client.renderer.entity.state.ArmedEntityRenderState armed
				&& armed.mainArm == net.minecraft.world.entity.HumanoidArm.LEFT;
			var arm = left ? m.leftArm : m.rightArm;
			arm.xRot = Mth.lerp(data[3], arm.xRot, arm.xRot * 0.3F - ARM_UP);
		}
	}
}
