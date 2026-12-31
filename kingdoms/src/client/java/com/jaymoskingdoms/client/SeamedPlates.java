package com.jaymoskingdoms.client;

import com.jaymoskingdoms.BioResponses;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** A Seamed carapace knits across the ribs, then the forearms, then the shoulders. */
final class SeamedPlates {
	private record Growth(int layers, float spread) {}
	private static final RenderStateDataKey<Growth> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:seamed_plates");

	private SeamedPlates() {}

	private static final class Plates {
		static final Identifier SKIN = BioForms.texture(0, "plates");
		static final ModelPart RIBS = bake(CubeListBuilder.create()
			.texOffs(0, 0).addBox(-4, -2.5F, -1, 8, 3, 2)
			.texOffs(0, 0).addBox(-4, 0, -0.65F, 8, 3, 2));
		static final ModelPart CUFF = bake(CubeListBuilder.create().texOffs(20, 0).addBox(-2.5F, -2, -2.5F, 5, 4, 5));
		static final ModelPart CAP = bake(CubeListBuilder.create().texOffs(40, 0).addBox(-3, -1.5F, -3, 6, 3, 6));
	}

	private static ModelPart bake(CubeListBuilder boxes) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("plate", boxes, PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 32).bakeRoot();
	}

	static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Long stamp = entity.getAttached(BioResponses.PLATES);
		if (stamp == null) {
			state.setData(KEY, null);
			return;
		}
		float elapsed = entity.level().getGameTime() - (stamp >> 2) + (state.ageInTicks - entity.tickCount);
		float t = Mth.clamp(elapsed / 5, 0, 1);
		state.setData(KEY, new Growth((int) (stamp & 3), t * t * (3 - 2 * t)));
	}

	static void draw(PoseStack stack, SubmitNodeCollector out, int light, HumanoidModel<?> model, HumanoidRenderState state) {
		Growth growth = state.getData(KEY);
		if (growth == null) {
			return;
		}
		place(stack, out, light, model.body, Plates.RIBS, 0, 4, -2.6F, growth.layers == 1 ? growth.spread : 1);
		if (growth.layers >= 2) {
			for (int side = -1; side <= 1; side += 2) {
				ModelPart arm = side < 0 ? model.rightArm : model.leftArm;
				place(stack, out, light, arm, Plates.CUFF, side, 6.5F, 0, growth.layers == 2 ? growth.spread : 1);
				if (growth.layers == 3) {
					place(stack, out, light, arm, Plates.CAP, side, -1.65F, 0, growth.spread);
				}
			}
		}
	}

	private static void place(PoseStack stack, SubmitNodeCollector out, int light, ModelPart bone, ModelPart plate,
		float x, float y, float z, float spread) {
		if (!bone.visible || spread <= 0) {
			return;
		}
		stack.pushPose();
		bone.translateAndRotate(stack);
		stack.translate(x / 16, y / 16, z / 16);
		stack.scale(spread, spread, spread);
		out.order(1).submitModelPart(plate, stack, RenderTypes.entityCutout(Plates.SKIN), light, OverlayTexture.NO_OVERLAY, null, -1);
		stack.popPose();
	}
}
