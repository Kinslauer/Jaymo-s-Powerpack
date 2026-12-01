package com.jaymoskingdoms.client.monsters;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.monsters.frost.FrostAnchorThrown;
import com.jaymoskingdoms.monsters.frost.FrostGiant;
import com.jaymoskingdoms.monsters.frost.FrostGiants;
import com.geckolib.constant.dataticket.DataTicket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.Mth;

/**
 * The renderers of the frost giant and the anchor it throws ({@link FrostGiants}): each its GeckoLib model of the same name. The
 * giant's head turns where it looks; the anchor lies along its flight with its front away from its thrower, the chain trailing
 * back to them.
 */
public final class FrostGiantsClient {
	/** The giant's shadow (blocks). */
	static final float GIANT_SHADOW = 2.0F;

	private FrostGiantsClient() {
	}

	public static void register() {
		EntityRenderers.register(FrostGiants.FROST_GIANT, context -> new InhabitantRenderer<FrostGiant>(context, "frost_giant", 1.0F, GIANT_SHADOW, "head"));
		EntityRenderers.register(FrostGiants.FROST_ANCHOR_THROWN, AnchorRenderer::new);
	}

	/** The thrown anchor, pointed along the line from its thrower. */
	static final class AnchorRenderer extends GeoEntityRenderer<FrostAnchorThrown, EntityRenderState> {
		static final DataTicket<Float> YAW = DataTicket.create("jaymoskingdoms_anchor_yaw", Float.class);
		static final DataTicket<Float> PITCH = DataTicket.create("jaymoskingdoms_anchor_pitch", Float.class);

		AnchorRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<FrostAnchorThrown>(JaymosKingdoms.id("frost_anchor_thrown")));
		}

		@Override
		public void addRenderData(FrostAnchorThrown anchor, Void related, EntityRenderState state, float partialTick) {
			super.addRenderData(anchor, related, state, partialTick);
			state.addGeckolibData(YAW, Mth.lerp(partialTick, anchor.yRotO, anchor.getYRot()));
			state.addGeckolibData(PITCH, Mth.lerp(partialTick, anchor.xRotO, anchor.getXRot()));
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<EntityRenderState> info) {
			super.adjustRenderPose(info);
			PoseStack poseStack = info.poseStack();
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(180.0F - info.getOrDefaultGeckolibData(YAW, 0.0F))));
			poseStack.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(-info.getOrDefaultGeckolibData(PITCH, 0.0F))));
		}
	}
}
