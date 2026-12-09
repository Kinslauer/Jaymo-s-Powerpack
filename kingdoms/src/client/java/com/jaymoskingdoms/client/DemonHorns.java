package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * (Z Fighter beat sheet V1) The small horns of a demon village's people ({@code DemonFolk#ashen}): two short dark horns off
 * the brow, curving back over the head. Their ash skin is MCA's skin layer's ({@code McaVerdantSkinMixin}).
 */
final class DemonHorns {
	/** The horns' texture (tools/gen_demon_folk.py). */
	static final Identifier HORN = JaymosKingdoms.id("textures/entity/heritage/demon_horn.png");
	/** Where each horn starts (head space, pixels: either side of the middle, at the hairline) and how far it leans back. */
	static final float ROOT_X = 2.5F, ROOT_Y = -7.5F, ROOT_Z = -2.0F, LEAN = -0.6F, SPLAY = 0.3F, TIP_LEAN = -0.55F;
	private static ModelPart horns;

	private DemonHorns() {
	}

	private static ModelPart horns() {
		if (horns == null) {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			for (int side = -1; side <= 1; side += 2) {
				String name = side < 0 ? "right" : "left";
				PartDefinition horn = root.addOrReplaceChild(name, CubeListBuilder.create().texOffs(0, 0).addBox(-1.0F, -3.0F, -1.0F, 2.0F, 3.0F, 2.0F),
					PartPose.offsetAndRotation(side * ROOT_X, ROOT_Y, ROOT_Z, LEAN, 0.0F, side * SPLAY));
				horn.addOrReplaceChild(name + "_tip", CubeListBuilder.create().texOffs(8, 0).addBox(-0.5F, -2.5F, -0.5F, 1.0F, 2.5F, 1.0F),
					PartPose.offsetAndRotation(0.0F, -2.8F, 0.0F, TIP_LEAN, 0.0F, 0.0F));
			}
			horns = LayerDefinition.create(mesh, 16, 16).bakeRoot();
		}
		return horns;
	}

	/** The horns on {@code model}'s head (nothing while the head is hidden). */
	static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidModel<?> model) {
		if (!model.head.visible) {
			return;
		}
		poseStack.pushPose();
		model.head.translateAndRotate(poseStack);
		collector.order(1).submitModelPart(horns(), poseStack, RenderTypes.entityCutout(HORN), light, OverlayTexture.NO_OVERLAY, null, -1);
		poseStack.popPose();
	}
}
