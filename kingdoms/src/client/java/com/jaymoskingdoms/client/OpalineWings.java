package com.jaymoskingdoms.client;

import com.jaymoskingdoms.BioBuilt;
import com.jaymoskingdoms.OpalineFlight;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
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
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/** A beetle's elytra open first. Three pairs of crystal fans then unfold at the wrist. */
final class OpalineWings {
	private static final RenderStateDataKey<Float> SPREAD = RenderStateDataKey.create(() -> "jaymoskingdoms:opaline_spread");
	private static final float[] ANGLE = {2.38F, 1.60F, 0.89F}, LENGTH = {1.09F, 1.0F, 0.79F};

	private OpalineWings() {}

	// Bake on first use, after BioForms has initialised its texture cache.
	private static final class Parts {
		static final Identifier SKIN = BioForms.texture(BioBuilt.OPALINE, "wings");
		static final ModelPart CASE = bake(CubeListBuilder.create()
			.texOffs(0, 0).addBox(-2.5F, 0F, -1F, 5, 11, 2)
			.texOffs(14, 0).addBox(-1.5F, 11F, -1F, 3, 2, 2)
			.texOffs(24, 0).addBox(-0.5F, 13F, -0.5F, 1, 1, 1));
		static final ModelPart SPAR = bake(CubeListBuilder.create()
			.texOffs(0, 16).addBox(-2F, 0F, -0.5F, 4, 10, 1)
			.texOffs(10, 16).addBox(-1F, 1F, 0.5F, 2, 8, 1));
		static final ModelPart FAN = bake(CubeListBuilder.create()
			.texOffs(0, 28).addBox(-3F, 0F, -0.5F, 6, 7, 1)
			.texOffs(14, 28).addBox(-2F, 7F, -0.5F, 4, 3, 1)
			.texOffs(24, 28).addBox(-1F, 10F, -0.5F, 2, 2, 1)
			.texOffs(30, 28).addBox(-0.5F, 12F, -0.5F, 1, 2, 1));
		static final ModelPart BUD = bake(CubeListBuilder.create()
			.texOffs(0, 40).addBox(-1F, 0F, -1F, 2, 5, 2)
			.texOffs(8, 40).addBox(-0.5F, 5F, -0.5F, 1, 2, 1));
	}

	private static ModelPart bake(CubeListBuilder boxes) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("crystal", boxes, PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64).bakeRoot();
	}

	static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Long start = entity.getAttached(OpalineFlight.HINGE);
		if (start == null) {
			state.setData(SPREAD, null);
			return;
		}
		long elapsed = entity.level().getGameTime() + 1 - Math.abs(start);
		float t = Mth.clamp((elapsed + (state.ageInTicks - entity.tickCount)) / OpalineFlight.UNFOLD, 0, 1);
		state.setData(SPREAD, start > 0 ? t : 1 - t);
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	private static void piece(PoseStack pose, SubmitNodeCollector out, int light, ModelPart part) {
		out.order(1).submitModelPart(part, pose, RenderTypes.entityCutout(Parts.SKIN), light, OverlayTexture.NO_OVERLAY, null, -1);
	}

	static void buds(PoseStack pose, SubmitNodeCollector out, int light) {
		for (int side = -1; side <= 1; side += 2) {
			for (int i = 0; i < 3; i++) {
				pose.pushPose();
				pose.rotate(new Quaternionf().rotationX(1.57F).rotateZ(-side * (0.46F + i * 0.34F)));
				pose.translate(0, 1.5F / 16, 0);
				pose.scale(0.8F, LENGTH[i], 0.8F);
				piece(pose, out, light, Parts.BUD);
				pose.popPose();
			}
		}
	}

	static void draw(PoseStack pose, SubmitNodeCollector out, int light, ModelPart body, @Nullable HumanoidRenderState state) {
		Float spread = state == null ? null : state.getData(SPREAD);
		float t = spread == null ? 0 : spread;
		float time = state == null ? 0 : state.ageInTicks;
		float shell = ease(t / 0.46F);
		pose.pushPose();
		body.translateAndRotate(pose);
		for (int side = -1; side <= 1; side += 2) {
			pose.pushPose();
			pose.translate(side * 2.55F / 16, 1.4F / 16, 5.3F / 16);
			pose.rotate(new Quaternionf().rotationY(-side * shell * 0.54F).rotateX(0.09F).rotateZ(-side * (0.045F + 2.06F * shell)));
			piece(pose, out, light, Parts.CASE);
			pose.popPose();
			// Hidden fans cost no draws on the ground.
			if (t <= 0.10F) {
				continue;
			}
			for (int i = 0; i < 3; i++) {
				float open = ease((t - 0.10F - 0.04F * i) / 0.70F);
				float wrist = ease((t - 0.32F - 0.04F * i) / 0.60F);
				float beat = Mth.sin(time * 0.83F - i * 0.44F) * wrist;
				pose.pushPose();
				pose.translate(side * 2.45F / 16, (2 + i * 1.3F) / 16, (3.4F + i * 0.45F) / 16);
				pose.rotate(new Quaternionf().rotationY(-side * (0.36F * open + 0.29F * beat))
					.rotateZ(-side * (ANGLE[i] * open + 0.09F * beat)));
				float size = LENGTH[i] * (0.46F + 0.54F * open);
				pose.scale(size, size, size);
				piece(pose, out, light, Parts.SPAR);
				pose.translate(0, 9.6F / 16, 0);
				pose.rotate(new Quaternionf().rotationZ(-side * (3.08F * (1 - wrist) + 0.13F * beat)));
				piece(pose, out, light, Parts.FAN);
				pose.popPose();
			}
		}
		pose.popPose();
	}
}
