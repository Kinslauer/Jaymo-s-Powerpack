package com.jaymospowers.client.power.wind;

import com.jaymospowers.power.wind.WindModes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * (0.11.104) In the Thunderhead (both wind modes at once) the eyes go white and glow, storm-lit: an emissive pass over
 * the player's own skin, the white laid where that skin's own eyes are ({@link com.jaymospowers.client.SkinEyes}, worked out once per skin;
 * the stock spots, the default skins' eyes, while a skin downloads or when no eyes can be told apart). The crackling
 * lightning while flying is {@link WindAura}.
 */
final class WindStormEyes extends RenderLayer<AvatarRenderState, PlayerModel> {
	private WindStormEyes(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new WindStormEyes(avatar));
			}
		});
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Minecraft minecraft = Minecraft.getInstance();
		if (state.isInvisible || minecraft.level == null || com.jaymospowers.client.BodyCover.face(state)) {
			return;
		}
		Entity entity = minecraft.level.getEntity(state.id);
		if (!(entity instanceof Player player) || WindModes.mode(player) != WindModes.BOTH) {
			return;
		}
		// (0.21.13) on MCA's face and pose when MCA draws the player (McaLooks)
		Identifier eyes = com.jaymospowers.client.McaLooks.faceEyes(state, this.getParentModel(), com.jaymospowers.client.SkinEyes.WHITE, () -> com.jaymospowers.client.SkinEyes.white(state.skin.body().texturePath()));
		collector.order(2).submitModel(com.jaymospowers.client.McaLooks.glowBody(this.getParentModel()), state, poseStack, RenderTypes.eyes(eyes), lightCoords,
			OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
	}
}
