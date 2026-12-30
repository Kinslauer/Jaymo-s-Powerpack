package com.jaymospowers.client.ground;

import com.jaymospowers.ground.FirepitBlock;
import com.jaymospowers.ground.GroundSticks;
import com.jaymospowers.ground.Kindling;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.CampfireRenderer;
import net.minecraft.client.renderer.blockentity.state.CampfireRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The game's campfire renderer (the food on it), and over the wood the bundle of {@link Kindling} tucked in, while there is one. */
public final class KindledCampfireRenderer extends CampfireRenderer {
	/** How high the bundle lies (blocks): on a campfire's logs, and in the low firepit and bonfire. */
	private static final float ON_LOGS = 0.4F, IN_PIT = 0.22F;
	private static final float SIZE = 0.55F;

	private static final class State extends CampfireRenderState {
		final ItemStackRenderState kindling = new ItemStackRenderState();
		boolean kindled;
		float height;
	}

	private final ItemModelResolver itemModels;

	public KindledCampfireRenderer(BlockEntityRendererProvider.Context context) {
		super(context);
		this.itemModels = context.itemModelResolver();
	}

	@Override
	public CampfireRenderState createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(CampfireBlockEntity campfire, CampfireRenderState state, float partialTicks, Vec3 camera,
		ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		super.extractRenderState(campfire, state, partialTicks, camera, breakProgress);
		if (state instanceof State ours) {
			ours.kindled = campfire.hasAttached(Kindling.KINDLED);
			if (ours.kindled) {
				ours.height = campfire.getBlockState().is(GroundSticks.BONFIRE) || campfire.getBlockState().getBlock() instanceof FirepitBlock ? IN_PIT : ON_LOGS;
				this.itemModels.updateForTopItem(ours.kindling, new ItemStack(Kindling.KINDLING), ItemDisplayContext.FIXED, campfire.getLevel(), null, 0);
			}
		}
	}

	@Override
	public void submit(CampfireRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (!(state instanceof State ours) || !ours.kindled) {
			return;
		}
		// two of them crossed, lying flat
		for (int i = 0; i < 2; i++) {
			poseStack.pushPose();
			poseStack.translate(0.5F, ours.height + i * 0.03F, 0.5F);
			poseStack.rotateDegrees(Axis.YP, 20.0F + i * 90.0F);
			poseStack.rotateDegrees(Axis.XP, 90.0F);
			poseStack.scale(SIZE, SIZE, SIZE);
			ours.kindling.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}
}
