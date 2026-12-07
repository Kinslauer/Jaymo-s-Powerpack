package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Bards;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Paired tavern dance animation ({@link Bards#DANCING}): raises both arms toward the dance partner with a gentle
 * rhythmic sway and alternating footwork, phase-shifted between partner A and partner B so pairs move in harmony.
 */
public final class TavernDancePose {
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:tavern_dance_pose");

	private TavernDancePose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		int role = entity.getAttachedOrElse(Bards.DANCING, 0);
		if (role > 0 && !entity.isPassenger() && !entity.isSleeping()) {
			state.setData(KEY, new float[] {role, entity.tickCount + partialTicks});
		}
	}

	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		float[] data = living.getData(KEY);
		if (data == null) {
			return;
		}
		int role = (int) data[0];
		float age = data[1];
		float phase = role == 2 ? Mth.PI : 0.0F;
		float beat = Mth.sin(age * 0.24F + phase);
		float halfBeat = Mth.cos(age * 0.12F + phase);

		// Arms held forward/upward toward partner, swaying gently in time
		m.rightArm.xRot = -1.15F + beat * 0.18F;
		m.rightArm.yRot = -0.25F + halfBeat * 0.10F;
		m.rightArm.zRot = 0.22F + beat * 0.08F;

		m.leftArm.xRot = -1.15F - beat * 0.18F;
		m.leftArm.yRot = 0.25F + halfBeat * 0.10F;
		m.leftArm.zRot = -0.22F - beat * 0.08F;

		// Rhythmic stepping legs and subtle head tilt
		m.rightLeg.xRot = beat * 0.35F;
		m.leftLeg.xRot = -beat * 0.35F;
		m.head.zRot = halfBeat * 0.10F;
		m.head.xRot = -0.06F + Math.abs(beat) * 0.06F;
	}
}
