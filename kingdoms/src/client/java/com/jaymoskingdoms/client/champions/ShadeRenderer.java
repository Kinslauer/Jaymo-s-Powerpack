package com.jaymoskingdoms.client.champions;

import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.colossus.PatronShade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * Draws a patron's shade ({@link PatronShade}): the colossus's body ({@link ColossusRenderer.Body}, its pale skin leaning to
 * its patron's colour, lit by nothing but itself) at a man's height. Still while it watches or stands with its back turned;
 * when it lunges or runs, its stride is quick. It fades in slowly and is gone in a blink.
 */
public final class ShadeRenderer extends EntityRenderer<PatronShade, ColossusRenderer.State> {
	/** How see-through it is at its most solid (0-255): watching, back turned, lunging. */
	static final int WATCH_ALPHA = 150, AWAY_ALPHA = 210, LUNGE_ALPHA = 235;
	/** How much quicker than the colossus its stride is when it moves. */
	static final float QUICK = 7.0F;
	/** A shade stands a little under two blocks. */
	static final float SCALE = 0.95F;

	private final Map<Patron, ColossusRenderer.Body> bodies = new EnumMap<>(Patron.class);

	ShadeRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void register() {
		EntityRenderers.register(PatronShade.TYPE, ShadeRenderer::new);
	}

	@Override
	public ColossusRenderer.State createRenderState() {
		return new ColossusRenderer.State();
	}

	@Override
	public void extractRenderState(PatronShade s, ColossusRenderer.State state, float partialTicks) {
		super.extractRenderState(s, state, partialTicks);
		long now = s.level().getGameTime();
		if (s.seenAt < 0L) {
			s.seenAt = now;
		}
		float t = now + partialTicks;
		state.patron = s.patron();
		state.mode = s.mode();
		state.walking = s.mode() == PatronShade.LUNGE;
		state.yRot = s.getYRot(partialTicks);
		state.stride = t * QUICK;
		float in = Mth.clamp((t - s.seenAt) / PatronShade.FADE_IN, 0.0F, 1.0F);
		float out = s.goneAt < 0L ? 1.0F : 1.0F - Mth.clamp((t - s.goneAt) / PatronShade.FADE_OUT, 0.0F, 1.0F);
		state.there = Math.min(in, out);
		state.lift = 0.0F;
		state.lightCoords = 0xF000F0;
	}

	@Override
	public void submit(ColossusRenderer.State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.there <= 0.01F) {
			return;
		}
		ColossusRenderer.Body body = this.bodies.computeIfAbsent(state.patron, ColossusRenderer.Body::new);
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, 180.0F - state.yRot);
		poseStack.scale(SCALE, SCALE, SCALE);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -1.501F, 0.0F);
		int alpha = state.mode == PatronShade.LUNGE ? LUNGE_ALPHA : state.mode == PatronShade.AWAY ? AWAY_ALPHA : WATCH_ALPHA;
		collector.submitModel(body, state, poseStack, RenderTypes.entityTranslucentEmissive(ColossusRenderer.TEXTURE), state.lightCoords,
			OverlayTexture.NO_OVERLAY, ColossusRenderer.tint(state.patron, Math.round(alpha * state.there)), null, state.outlineColor);
		poseStack.popPose();
	}
}
