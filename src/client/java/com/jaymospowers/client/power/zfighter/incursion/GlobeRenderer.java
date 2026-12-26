package com.jaymospowers.client.power.zfighter.incursion;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.incursion.Globe;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Draws a {@link Globe}: a ball of the game's own water, in the colour of the water round there, its skin never still. */
public final class GlobeRenderer extends EntityRenderer<Globe, GlobeRenderer.State> {
	private static final Identifier WATER = Identifier.withDefaultNamespace("textures/block/water_still.png");
	/** The still water's pictures one under another in that file, and how long each shows (ticks). */
	private static final int FRAMES = 32, FRAME_TICKS = 2;
	/** Faces round it and from top to bottom, and with low-end mode on. */
	private static final int ROUND = 14, DOWN = 9, ROUND_LOW = 8, DOWN_LOW = 5;
	/** How far its skin heaves, by itself and just after it has run together with another (of its size), and how fast. */
	private static final float HEAVES = 0.07F, HEAVES_MORE = 0.2F, FAST = 0.13F;
	private static final int ALPHA = 0xD0;

	static final class State extends EntityRenderState {
		float size, heaves, age;
		int color, frame;
	}

	GlobeRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void init() {
		EntityRendererRegistry.register(Globe.TYPE, GlobeRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Globe entity, float partialTicks) {
		return entity.getBoundingBox().inflate(entity.size() * 0.4);
	}

	@Override
	public void extractRenderState(Globe entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		float shakes = entity.shakes(partialTicks);
		state.size = entity.size();
		state.age = entity.tickCount + partialTicks + entity.getId() * 19 % 700;
		state.heaves = HEAVES + HEAVES_MORE * shakes * shakes;
		state.frame = entity.tickCount / FRAME_TICKS % FRAMES;
		state.color = ALPHA << 24 | (entity.level() instanceof ClientLevel level ? BiomeColors.getAverageWaterColor(level, entity.blockPosition()) & 0xFFFFFF : 0x3F76E4);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		boolean low = LowEndMode.on();
		int round = low ? ROUND_LOW : ROUND, down = low ? DOWN_LOW : DOWN;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(WATER), (pose, buffer) -> {
			for (int i = 0; i < down; i++) {
				for (int j = 0; j < round; j++) {
					// (seen from outside, the corners in turn)
					vertex(state, buffer, pose, i, j, round, down);
					vertex(state, buffer, pose, i, j + 1, round, down);
					vertex(state, buffer, pose, i + 1, j + 1, round, down);
					vertex(state, buffer, pose, i + 1, j, round, down);
				}
			}
		});
		super.submit(state, poseStack, collector, camera);
	}

	private static void vertex(State state, VertexConsumer buffer, PoseStack.Pose pose, int i, int j, int round, int down) {
		float t = Mth.PI * i / down, p = Mth.TWO_PI * (j % round) / round, s = Mth.sin(t), a = state.age * FAST;
		float x = s * Mth.cos(p), y = Mth.cos(t), z = s * Mth.sin(p);
		// two slow swells through it, and a flattening and drawing out
		float swell = Mth.sin(x * 2.6F + a) + Mth.sin(z * 3.1F - a * 1.3F + y * 2.0F);
		float r = state.size * (1.0F + state.heaves * 0.5F * swell), tall = 1.0F + state.heaves * Mth.sin(a * 0.8F), wide = 1.0F / Mth.sqrt(tall);
		// (the picture once down it, and round one half and back round the other, inside the frame that's showing)
		float u = 1.0F - Math.abs(1.0F - 2.0F * j / round), v = (state.frame + Mth.clamp(i / (float) down, 0.02F, 0.98F)) / FRAMES;
		buffer.addVertex(pose, x * r * wide, y * r * tall, z * r * wide).setColor(state.color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(state.lightCoords).setNormal(pose, x, y, z);
	}
}
