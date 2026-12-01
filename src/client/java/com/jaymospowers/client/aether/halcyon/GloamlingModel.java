package com.jaymospowers.client.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;

/** Malgrin's spawn: a small rot-crawler with four splayed legs, ported from Duskreach's creature models. */
public final class GloamlingModel extends EntityModel<GloamlingModel.State> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosPowers.id("gloamling"), "main");

	public static LayerDefinition layer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition body = root.addOrReplaceChild(
			"body",
			CubeListBuilder.create()
				.texOffs(0, 0)
				.addBox(-3.0F, -4.0F, -3.0F, 6.0F, 4.0F, 6.0F)
				.texOffs(0, 10)
				.addBox(-1.5F, -3.5F, -3.5F, 3.0F, 3.0F, 1.0F)
				.texOffs(8, 10)
				.addBox(-1.0F, -6.0F, -1.0F, 1.0F, 2.0F, 1.0F)
				.texOffs(8, 10)
				.addBox(1.0F, -5.5F, 1.0F, 1.0F, 2.0F, 1.0F),
			PartPose.offset(0.0F, 21.0F, 0.0F)
		);

		for (int i = 0; i < 4; i++) {
			float x = (i & 1) == 0 ? 3.0F : -3.0F;
			float z = (i & 2) == 0 ? 2.0F : -2.0F;
			body.addOrReplaceChild(
				"leg" + i,
				CubeListBuilder.create().texOffs(0, 16).addBox((i & 1) == 0 ? 0.0F : -6.0F, -0.5F, -0.5F, 6.0F, 1.0F, 1.0F),
				PartPose.offset(x, -1.0F, z)
			);
		}

		return LayerDefinition.create(mesh, 32, 32);
	}

	private final ModelPart body;
	private final ModelPart[] legs = new ModelPart[4];

	public GloamlingModel(ModelPart root) {
		super(root, RenderTypes::entityCutout);
		this.body = root.getChild("body");

		for (int i = 0; i < 4; i++) {
			this.legs[i] = this.body.getChild("leg" + i);
		}
	}

	@Override
	public void setupAnim(GloamlingModel.State s) {
		super.setupAnim(s);
		float walk = s.walkAnimationPos * 2.2F;
		float amp = Math.min(1.0F, s.walkAnimationSpeed * 2.0F);

		for (int i = 0; i < 4; i++) {
			float side = (i & 1) == 0 ? 1.0F : -1.0F;
			this.legs[i].zRot = side * (0.55F + Mth.sin(walk + i * 1.6F) * 0.35F * amp);
			this.legs[i].yRot = Mth.cos(walk + i * 1.6F) * 0.4F * amp;
		}

		this.body.y = 21.0F + Mth.abs(Mth.sin(walk)) * -0.8F * amp;
		this.body.yRot = s.yRot * (float) (Math.PI / 180.0) * 0.3F;
	}

	public static class State extends LivingEntityRenderState {
	}
}
