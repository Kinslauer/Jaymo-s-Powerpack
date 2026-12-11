package com.jaymoskitchen.pw.client.jump;

import com.jaymoskitchen.pw.mortal.AirCombo;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;

/**
 * A body stepped on ({@link AirCombo#STOMPED}) is drawn squeezed down a moment and springs back (Andy, 2026-12-02:
 * "squeezing down a bit when on the ground"): flattened {@link #GROUND} on its feet, {@link #AIR} in the air (where the
 * reel of a hit does the rest), over {@link #TICKS} ticks, the squeeze sharp and the spring back slower.
 */
public final class StepSquash {
	static final float TICKS = 9.0F, GROUND = 0.22F, AIR = 0.08F;
	/** Share of {@link #TICKS} it takes to squeeze down; the rest springs back. */
	static final float DOWN_SHARE = 0.25F;

	/** How squeezed the body is this frame (0 none). */
	static final RenderStateDataKey<Float> SQUASH = RenderStateDataKey.create(() -> "jaymoskitchen:step_squash");

	private StepSquash() {
	}

	/** From the living and avatar renderers' extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Long at = entity.getAttached(AirCombo.STOMPED);
		if (at == null) {
			state.setData(SQUASH, null);
			return;
		}
		float age = entity.level().getGameTime() - at + partialTicks;
		if (age < 0.0F || age >= TICKS) {
			state.setData(SQUASH, null);
			return;
		}
		float t = age / TICKS;
		float shape = t < DOWN_SHARE ? t / DOWN_SHARE : (1.0F - t) / (1.0F - DOWN_SHARE);
		state.setData(SQUASH, shape * (entity.onGround() ? GROUND : AIR));
	}

	/** From LivingEntityRenderer#scale: squeezed down, and a little out to the sides to keep its bulk. */
	public static void scale(LivingEntityRenderState state, PoseStack pose) {
		Float squash = state.getData(SQUASH);
		if (squash != null && squash > 0.0F) {
			pose.scale(1.0F + squash * 0.5F, 1.0F - squash, 1.0F + squash * 0.5F);
		}
	}
}
