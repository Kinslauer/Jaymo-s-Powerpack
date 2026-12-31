package com.jaymoskingdoms.client.dog;

import com.jaymoskingdoms.world.animals.Hounds;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.mixin.tweaks.WolfModelAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * A dog that takes after its owner ({@link Hounds#LOOK}): old scars over its coat (blood), bright eyes that catch the
 * light (light); and what a fetching dog carries, crossways in its mouth.
 */
final class DogLooks extends RenderLayer<WolfRenderState, WolfModel> {
	static final Identifier SCARS = JaymosKingdoms.id("textures/entity/dog/scars.png");
	static final Identifier EYES = JaymosKingdoms.id("textures/entity/dog/bright_eyes.png");
	/** Where the mouth is in the head's space (pixels), and how big what it carries is drawn. */
	static final float MOUTH_X = 1.0F, MOUTH_Y = 2.0F, MOUTH_Z = -5.5F, CARRY_SIZE = 0.55F;

	private final ItemStackRenderState item = new ItemStackRenderState();

	DogLooks(RenderLayerParent<WolfRenderState, WolfModel> renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, WolfRenderState state, float yRot, float xRot) {
		if (state.isInvisible) {
			return;
		}
		Integer look = state.getData(DogTricksClient.LOOK);
		if (look != null && look != 0 && !state.isBaby) {
			if ((look & Hounds.SCARRED) != 0) {
				collector.order(1).submitModel(this.getParentModel(), state, poseStack, RenderTypes.entityCutout(SCARS), lightCoords,
					OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			}
			if ((look & Hounds.BRIGHT) != 0) {
				collector.order(2).submitModel(this.getParentModel(), state, poseStack, RenderTypes.eyes(EYES), lightCoords,
					OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			}
		}
		ItemStack carried = state.getData(DogTricksClient.CARRIED);
		if (carried == null || !(this.getParentModel() instanceof WolfModelAccessor parts)) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.getItemModelResolver().updateForTopItem(this.item, carried, ItemDisplayContext.GROUND, minecraft.level, null, 0);
		poseStack.pushPose();
		this.getParentModel().root().translateAndRotate(poseStack);
		parts.jaymoskingdoms$head().translateAndRotate(poseStack);
		poseStack.translate(MOUTH_X / 16.0F, MOUTH_Y / 16.0F, MOUTH_Z / 16.0F);
		// crossways, held by the middle
		poseStack.rotateDegrees(Axis.YP, 90.0F);
		poseStack.rotateDegrees(Axis.ZP, 180.0F);
		poseStack.scale(CARRY_SIZE, CARRY_SIZE, CARRY_SIZE);
		this.item.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}
}
