package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.zfighter.parthenon.Inside;
import com.jaymospowers.power.zfighter.parthenon.StarHeart;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Draws the Parthenon's heart: lights turning through one another, beating faster and going from red to white as it fills ({@link StarHeart#heat}). */
public final class StarHeartRenderer extends EntityRenderer<StarHeart, StarHeartRenderer.State> {
	/** Its lights: half the side of each, how fast it turns (radians a tick), and its colour cold and full. */
	private static final float[] HALF = {2.3F, 1.8F, 1.25F}, TURNS = {0.011F, -0.019F, 0.034F};
	private static final int[] COLD = {0x501008, 0x802010, 0xC04018}, FULL = {0xC06020, 0xFFB050, 0xFFFFE8};
	/** A beat: how long (ticks) cold and full, and how much it swells. */
	private static final float SLOW = 34.0F, FAST = 9.0F, SWELLS = 0.09F;

	static final class State extends EntityRenderState {
		float heat;
	}

	private StarHeartRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void init() {
		EntityRendererRegistry.register(Inside.HEART, StarHeartRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(StarHeart entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.heat = entity.heat();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		float beat = Mth.sin(state.ageInTicks * Mth.TWO_PI / Mth.lerp(state.heat, SLOW, FAST)), size = 1.0F + SWELLS * Math.max(0.0F, beat) * (1.0F + state.heat);
		Vec3 centre = new Vec3(0.0, 3.0, 0.0);
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < HALF.length; i++) {
				Flat.cube(buffer, pose, centre, HALF[i] * size, state.ageInTicks * TURNS[i] + i, mix(COLD[i], FULL[i], state.heat));
				Flat.cube(buffer, pose, centre, HALF[i] * size * 0.8F, state.ageInTicks * -TURNS[i] * 1.6F + i * 2.0F, mix(COLD[i], FULL[i], state.heat));
			}
		});
		super.submit(state, poseStack, collector, camera);
	}

	private static int mix(int a, int b, float t) {
		return HighSkyClient.mix(a, b, t);
	}
}
