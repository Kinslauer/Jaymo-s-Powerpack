package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.ReinforcedChest;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.object.chest.ChestModel;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.Vec3;

/**
 * A {@link ReinforcedChest} in the world: vanilla's single chest model in Conczin's iron-bound texture (Immersive
 * Pillagers, GPL-3.0, with his permission; textures/entity/chest/reinforced_chest.png, in the chest atlas as vanilla's
 * chests are), its lid lifting as a chest's does.
 */
public final class ReinforcedChestRenderer implements BlockEntityRenderer<ReinforcedChest.Entity, ReinforcedChestRenderer.State> {
	private static final SpriteId SPRITE = Sheets.CHEST_MAPPER.apply(JaymosKingdoms.id("reinforced_chest"));

	private final ChestModel model;
	private final SpriteGetter sprites;

	public ReinforcedChestRenderer(BlockEntityRendererProvider.Context context) {
		this.model = new ChestModel(context.bakeLayer(ChestRenderer.LAYERS.single()));
		this.sprites = context.sprites();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ReinforcedChest.Entity chest, State state, float partialTicks, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(chest, state, partialTicks, camera, breakProgress);
		state.facing = chest.getBlockState().hasProperty(ChestBlock.FACING) ? chest.getBlockState().getValue(ChestBlock.FACING) : Direction.SOUTH;
		state.open = chest.getOpenNess(partialTicks);
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		pose.pushPose();
		pose.mulPose(ChestRenderer.modelTransformation(state.facing));
		float open = 1.0F - state.open;
		open = 1.0F - open * open * open;
		collector.submitModel(this.model, open, pose, state.lightCoords, OverlayTexture.NO_OVERLAY, -1, SPRITE, this.sprites, 0);
		if (state.breakProgress != null) {
			collector.order(1).submitCrumblingOverlay(this.model, open, pose, SPRITE.renderType(this.model.renderType()), state.lightCoords,
				OverlayTexture.NO_OVERLAY, 0, state.breakProgress);
		}
		pose.popPose();
	}

	/** What a reinforced chest needs to be drawn: which way it faces and how far its lid is up. */
	public static final class State extends BlockEntityRenderState {
		Direction facing = Direction.SOUTH;
		float open;
	}
}
