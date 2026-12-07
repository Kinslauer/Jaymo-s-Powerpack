package com.jaymospowers.client.fx;

import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktideShade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Translucent articulated player model renderer for Spirit Projection and Darktide Shade / Mirror Shade
 * ({@code av-model-spirit}). Renders the player's own articulated model with a translucent spectral pass instead of
 * the static single-bone {@code spirit_player.geo.json}, while Mana Spirits keep their existing {@code SpiritFigure}
 * and {@code SpiritArms}.
 */
public final class SpiritPlayerPass {
	/** Outer aura scale and alpha for a player walking as a Darktide Night Shade. */
	static final float SHADE_AURA_SCALE = 1.045F, SHADE_AURA_ALPHA = 0.36F;
	public static final int SPIRIT_LIGHT = 0xF000F0, SHADE_LIGHT = 0x500050;

	private SpiritPlayerPass() {
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(SpiritPlayerPass::renderShades);
	}

	/**
	 * Submits a translucent articulated copy of {@code owner}'s own player model at world position {@code at}, rotated
	 * to {@code yaw}, tinted by {@code rgb} with {@code alpha} (0..1) and optional extra {@code scaleMul}.
	 */
	public static void render(SubmitNodeCollector collector, PoseStack poseStack, Vec3 camera,
		AvatarRenderState state, AvatarRenderer<?> renderer, Vec3 at, float yaw, float scaleMul, int rgb, float alpha, int light) {
		float a = Mth.clamp(alpha, 0.0F, 1.0F);
		if (a <= 0.01F) {
			return;
		}
		int tint = ARGB.color(Math.round(a * 255.0F), rgb);
		float s = state.scale * scaleMul;
		poseStack.pushPose();
		poseStack.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
		poseStack.scale(s, s, s);
		poseStack.rotateDegrees(Axis.YP, 180.0F - yaw);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.scale(0.9375F, 0.9375F, 0.9375F);
		poseStack.translate(0.0F, -1.501F, 0.0F);
		collector.submitModel(renderer.getModel(), state, poseStack, RenderTypes.entityTranslucent(renderer.getTextureLocation(state)),
			light, OverlayTexture.NO_OVERLAY, tint, null, EntityRenderState.NO_OUTLINE);
		poseStack.popPose();
	}

	/** Renders a subtle translucent spectral articulated aura shell over every Darktide Night Shade in view. */
	private static void renderShades(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		var dispatcher = minecraft.getEntityRenderDispatcher();
		for (Player player : level.players()) {
			if (!DarktideShade.shade(player)) {
				continue;
			}
			// Skip first-person self camera to avoid clipping into POV
			if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
				continue;
			}
			AvatarRenderState state = findOrExtract(context, dispatcher, player, partial);
			if (state == null) {
				continue;
			}
			AvatarRenderer<?> renderer = dispatcher.getRenderer(state);
			float pulse = 0.85F + 0.15F * Mth.sin((level.getGameTime() + partial) * 0.14F);
			Vec3 pos = player.getPosition(partial);
			float yaw = Mth.lerp(partial, player.yBodyRotO, player.yBodyRot);
			render(context.submitNodeCollector(), context.poseStack(), camera, state, renderer, pos, yaw,
				SHADE_AURA_SCALE, DarktideLooks.MIRROR, SHADE_AURA_ALPHA * pulse, SHADE_LIGHT);
		}
	}

	private static AvatarRenderState findOrExtract(LevelRenderContext context,
		net.minecraft.client.renderer.entity.EntityRenderDispatcher dispatcher, Player owner, float partial) {
		for (EntityRenderState s : context.levelState().entityRenderStates) {
			if (s instanceof AvatarRenderState avatar && avatar.id == owner.getId()) {
				return avatar;
			}
		}
		return dispatcher.extractEntity(owner, partial) instanceof AvatarRenderState extracted ? extracted : null;
	}
}
