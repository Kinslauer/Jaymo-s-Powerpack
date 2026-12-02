package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ShopStallEntity;
import com.jaymoskingdoms.TradeCityBlocks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What a trade city's market stall sells ({@link ShopStallEntity#ware}), shown turning slowly on its counter, as
 * Celestial Ascent's stall shows it (by lonitys, GNU GPL v3).
 */
public class ShopStallRenderer implements BlockEntityRenderer<ShopStallEntity, ShopStallRenderer.State> {
	/** Degrees the ware turns per tick; the counter's top (blocks) and how high the ware's middle sits over it; its size. */
	static final float SPIN = 1.2F, COUNTER = 0.75F, RISE = 0.25F, SCALE = 0.5F;

	public static class State extends BlockEntityRenderState {
		final ItemStackRenderState item = new ItemStackRenderState();
		boolean empty;
		float age;
	}

	private final ItemModelResolver itemModels;

	public ShopStallRenderer(BlockEntityRendererProvider.Context context) {
		this.itemModels = context.itemModelResolver();
	}

	public static void register() {
		BlockEntityRenderers.register(TradeCityBlocks.STALL_ENTITY, ShopStallRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ShopStallEntity stall, State state, float partialTicks, Vec3 camera,
		ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(stall, state, partialTicks, camera, breakProgress);
		ItemStack ware = stall.ware();
		state.empty = ware.isEmpty() || stall.getLevel() == null;
		if (state.empty) {
			return;
		}
		state.age = stall.getLevel().getGameTime() + partialTicks + (stall.getBlockPos().asLong() & 63);
		this.itemModels.updateForTopItem(state.item, ware, ItemDisplayContext.GROUND, stall.getLevel(), null, (int)stall.getBlockPos().asLong());
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.empty) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(0.5F, COUNTER + RISE, 0.5F);
		poseStack.rotateDegrees(Axis.YP, state.age * SPIN);
		poseStack.scale(SCALE, SCALE, SCALE);
		state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}
}
