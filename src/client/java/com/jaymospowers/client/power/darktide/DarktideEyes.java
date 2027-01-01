package com.jaymospowers.client.power.darktide;

import com.jaymospowers.client.BodyCover;
import com.jaymospowers.client.McaLooks;
import com.jaymospowers.client.SkinEyes;
import com.jaymospowers.client.fx.Crystal;
import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktideMove;
import com.jaymospowers.power.darktide.DarktideShade;
import com.jaymospowers.power.darktide.DarktideState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * What a Darktide user's body wears over its skin. The eyes (Andy, 2027-01-01: "Darktides should get the eyes during abilities and the
 * whole time they are in shadow form"): pale and lit, where that face's own eyes are. And the shade's shell of dark crystal, drawn here on
 * the body itself, in its pose and its size, so the one never comes through the other.
 */
final class DarktideEyes extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** How brightly the eyes are lit (0-1); absent when they aren't. */
	static final RenderStateDataKey<Float> GLOW = RenderStateDataKey.create(() -> "jaymospowers:darktide_eyes");
	/** The eyes go out over this long after a move (ticks). */
	static final float FADE = 10.0F;
	/** When in {@link DarktideMove#RISE} (0-1) a shade's eyes open. */
	static final float OPEN_FROM = 0.78F, OPEN_TO = 0.92F;
	/** The shell: how much bigger than the body, how solid, how far its edges go to white and how solid its plates are. */
	static final float SHELL_SCALE = 1.045F, SHELL_ALPHA = 0.36F, SHELL_EDGE_PALE = 0.4F, SHELL_FILL = 0.8F;
	/** The middle of the body the shell grows about (blocks under the neck). */
	private static final float SHELL_MIDDLE = 0.7F;

	private DarktideEyes(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new DarktideEyes(avatar));
			}
		});
	}

	static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		float glow = entity instanceof Player player ? glow(player, partialTicks) : 0.0F;
		state.setData(GLOW, glow > 0.01F ? glow : null);
	}

	private static float glow(Player player, float partialTicks) {
		float now = player.level().getGameTime() + partialTicks;
		DarktideState.Move move = player.getAttached(DarktideState.MOVE);
		float since = move == null ? Float.MAX_VALUE : now - move.start();
		if (DarktideShade.shade(player)) {
			if (move == null || move.kind() != DarktideMove.RISE || since >= move.duration()) {
				return 1.0F;
			}
			return Mth.clamp((since / move.duration() - OPEN_FROM) / (OPEN_TO - OPEN_FROM), 0.0F, 1.0F);
		}
		float glow = 0.0F;
		if (move != null && since >= 0.0F && move.kind() != DarktideMove.REEL && move.kind() != DarktideMove.STAGGER) {
			glow = 1.0F - Math.max(0.0F, since - move.duration()) / FADE;
		}
		Long lit = player.getAttached(DarktideState.EYES);
		if (lit != null) {
			glow = Math.max(glow, Math.min(1.0F, (lit - now) / FADE));
		}
		return Mth.clamp(glow, 0.0F, 1.0F);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible) {
			return;
		}
		if (state.getData(DarktidePose.RISEN) != null) {
			shell(poseStack, collector, state);
		}
		Float glow = state.getData(GLOW);
		if (glow == null || BodyCover.face(state)) {
			return;
		}
		Identifier eyes = McaLooks.faceEyes(state, this.getParentModel(), SkinEyes.WHITE, () -> SkinEyes.white(state.skin.body().texturePath()));
		collector.order(3).submitModel(McaLooks.glowBody(this.getParentModel()), state, poseStack, RenderTypes.eyes(eyes), lightCoords,
			OverlayTexture.NO_OVERLAY, ARGB.colorFromFloat(glow, glow, glow, glow), null, state.outlineColor);
	}

	private void shell(PoseStack poseStack, SubmitNodeCollector collector, AvatarRenderState state) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player != null && state.id == minecraft.player.getId() && minecraft.options.getCameraType().isFirstPerson()) {
			// (in first person it would stand in the view)
			return;
		}
		PlayerModel model = this.getParentModel();
		if (McaLooks.villagerBody(state)) {
			model = McaLooks.skinBody(model);
			McaLooks.poseLikeBody(state, model);
		}
		// the body alone: the skin's outer layer would double every plate
		ModelPart[] outer = {model.hat, model.jacket, model.leftSleeve, model.rightSleeve, model.leftPants, model.rightPants};
		boolean[] shown = new boolean[outer.length];
		for (int i = 0; i < outer.length; i++) {
			shown[i] = outer[i].visible;
			outer[i].visible = false;
		}
		float pulse = 0.85F + 0.15F * Mth.sin(state.ageInTicks * 0.14F);
		int body = 0xFF000000 | DarktideLooks.MIRROR;
		poseStack.pushPose();
		poseStack.translate(0.0F, SHELL_MIDDLE, 0.0F);
		poseStack.scale(SHELL_SCALE, SHELL_SCALE, SHELL_SCALE);
		poseStack.translate(0.0F, -SHELL_MIDDLE, 0.0F);
		Crystal.submit(collector, poseStack, model.root(), 0, Crystal.Cut.of(state.id * 31L), body, Crystal.edgeOf(body, SHELL_EDGE_PALE),
			SHELL_ALPHA * pulse * SHELL_FILL, SHELL_ALPHA * pulse, null, null);
		poseStack.popPose();
		for (int i = 0; i < outer.length; i++) {
			outer[i].visible = shown[i];
		}
	}
}
