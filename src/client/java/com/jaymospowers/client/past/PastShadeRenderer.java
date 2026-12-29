package com.jaymospowers.client.past;

import com.jaymospowers.past.PastShade;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;

/** Draws a {@link PastShade} as the player it was: their own skin, pale and half there, wavering a little. */
public final class PastShadeRenderer extends MobRenderer<PastShade, AvatarRenderState, PlayerModel> {
	/** Its look (ARGB), how much it wavers, and how fast. */
	private static final int TINT = 0x86FFEBCB;
	private static final float WAVERS = 0.2F, SPEED = 0.09F;

	private final PlayerModel wide, slim;
	private final PlayerSkinRenderCache skins;

	public PastShadeRenderer(EntityRendererProvider.Context context) {
		super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.0F);
		this.wide = this.model;
		this.slim = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
		this.skins = context.getPlayerSkinRenderCache();
	}

	@Override
	public AvatarRenderState createRenderState() {
		return new AvatarRenderState();
	}

	@Override
	public void extractRenderState(PastShade shade, AvatarRenderState state, float partialTicks) {
		super.extractRenderState(shade, state, partialTicks);
		HumanoidMobRenderer.extractHumanoidRenderState(shade, state, partialTicks, this.itemModelResolver);
		state.skin = this.skins.getOrDefault(shade.profile()).playerSkin();
		state.id = shade.getId();
	}

	@Override
	public void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = state.skin.model() == PlayerModelType.SLIM ? this.slim : this.wide;
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	public Identifier getTextureLocation(AvatarRenderState state) {
		return state.skin.body().texturePath();
	}

	@Override
	protected void scale(AvatarRenderState state, PoseStack poseStack) {
		poseStack.scale(0.9375F, 0.9375F, 0.9375F); // as players are drawn
	}

	@Override
	protected int getModelTint(AvatarRenderState state) {
		float wave = Mth.sin(state.ageInTicks * SPEED + state.id * 1.7F) * 0.5F + 0.5F;
		return ARGB.color(Math.round(ARGB.alpha(TINT) * (1.0F - WAVERS * wave)), ARGB.red(TINT), ARGB.green(TINT), ARGB.blue(TINT));
	}
}
