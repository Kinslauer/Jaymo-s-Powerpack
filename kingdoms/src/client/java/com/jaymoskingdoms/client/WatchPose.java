package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.stealth.Wariness;
import com.jaymoskingdoms.fight.stealth.Watchfulness;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Andy's stealth pick s5 (2026-12-17): you can tell how watchful a guard is by watching ({@link Watchfulness}). Standing
 * about, a lazy one slouches, the head a little down, and now and then yawns (head back, a hand to the mouth); a watchful
 * one keeps turning the head, scanning. Not while they walk, nor while something's off ({@code WaryPose} has them then).
 */
public final class WatchPose {
	/** This frame's {kind, age in ticks, how still (1 stood, 0 walking)} on its render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:watch");
	/** A lazy one yawns once every this many ticks, for this long. */
	static final int YAWN_EVERY = 420, YAWN_TICKS = 45;
	/** The slouch (radians, the head and body forward), and a watchful one's scan (radians either way, and its pace). */
	static final float SLOUCH = 0.12F, SCAN = 0.55F, SCAN_PACE = 0.035F;

	private WatchPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Integer kind = entity.getAttached(Watchfulness.KIND);
		Integer wary = entity.getAttached(Wariness.POSE);
		if (kind == null || kind == Watchfulness.PLAIN || wary != null && wary != Wariness.NONE) {
			state.setData(KEY, null);
			return;
		}
		state.setData(KEY, new float[] {kind, entity.tickCount + partialTicks + (entity.getId() * 37 % YAWN_EVERY), 0.0F});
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
		// standing about only: walking, the pose fades out
		float still = 1.0F - Mth.clamp(living.walkAnimationSpeed * 4.0F, 0.0F, 1.0F);
		if (still <= 0.01F || !(model instanceof HeadedModel headed)) {
			return;
		}
		float age = data[1];
		if ((int) data[0] == Watchfulness.WATCHFUL) {
			// scanning: the head turns slowly one way and back
			headed.getHead().yRot += Mth.sin(age * SCAN_PACE) * SCAN * still;
			return;
		}
		// lazy: a slouch, and now and then a yawn
		float in = age % YAWN_EVERY;
		float yawn = in < YAWN_TICKS ? Mth.sin(in / YAWN_TICKS * Mth.PI) : 0.0F;
		headed.getHead().xRot += (SLOUCH - yawn * 0.55F) * still;
		if (model instanceof HumanoidModel<?> m) {
			m.body.xRot += SLOUCH * 0.5F * still;
			// the hand up to the mouth
			m.leftArm.xRot = Mth.lerp(yawn * still, m.leftArm.xRot, -2.3F);
			m.leftArm.yRot = Mth.lerp(yawn * still, m.leftArm.yRot, 0.45F);
		}
	}
}
