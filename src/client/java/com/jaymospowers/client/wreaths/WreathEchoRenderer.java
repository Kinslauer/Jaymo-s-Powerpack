package com.jaymospowers.client.wreaths;

import com.jaymospowers.wreaths.WreathEcho;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;

/** Draws a {@link WreathEcho} as whoever left it, in their own skin, but all of it the wreath's light: seen through, bright in the dark, and never quite still. */
public final class WreathEchoRenderer extends MobRenderer<WreathEcho, AvatarRenderState, PlayerModel> {
	/** How much of it there is (0 to 255), how much of that comes and goes and how fast, and how near white the wreath's light is over it. */
	private static final int THERE = 0xB4;
	private static final float WAVERS = 0.25F, SPEED = 0.11F, PALE = 0.35F;
	private static final RenderStateDataKey<Integer> COLOR = RenderStateDataKey.create(() -> "jaymospowers:wreath_echo");

	private final PlayerModel wide, slim;
	private final PlayerSkinRenderCache skins;

	public WreathEchoRenderer(EntityRendererProvider.Context context) {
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
	public void extractRenderState(WreathEcho echo, AvatarRenderState state, float partialTicks) {
		super.extractRenderState(echo, state, partialTicks);
		HumanoidMobRenderer.extractHumanoidRenderState(echo, state, partialTicks, this.itemModelResolver);
		state.skin = this.skins.getOrDefault(echo.profile()).playerSkin();
		state.id = echo.getId();
		state.setData(COLOR, echo.wreath().color);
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
	protected RenderType getRenderType(AvatarRenderState state, boolean bodyVisible, boolean translucent, boolean glowing) {
		return RenderTypes.entityTranslucentEmissive(getTextureLocation(state));
	}

	@Override
	protected int getModelTint(AvatarRenderState state) {
		Integer color = state.getData(COLOR);
		int rgb = color == null ? 0xFFFFFF : color;
		float wave = Mth.sin(state.ageInTicks * SPEED + state.id * 1.7F) * 0.5F + 0.5F;
		return ARGB.color(Math.round(THERE * (1.0F - WAVERS * wave)), pale(ARGB.red(rgb)), pale(ARGB.green(rgb)), pale(ARGB.blue(rgb)));
	}

	private static int pale(int part) {
		return Math.round(Mth.lerp(PALE, part, 255));
	}
}
