package com.jaymoskingdoms.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * The walled city's machine (our own): a drum on four splayed legs, and over it a yoke that turns with a long arm between its cheeks, a
 * round lamp for an eye and a brass counterweight behind. Texture 64x64, painted by {@code kingdoms/tools/gen_spared_things.py}, which knows these boxes.
 */
final class SparedMachineModel extends EntityModel<SparedMachineRenderer.State> {
	private final ModelPart yoke, arm, rope;

	SparedMachineModel(ModelPart root) {
		super(root);
		this.yoke = root.getChild("yoke");
		this.arm = this.yoke.getChild("arm");
		this.rope = this.arm.getChild("rope");
	}

	static LayerDefinition createBodyLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("drum", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -6.0F, -4.0F, 8.0F, 6.0F, 8.0F), PartPose.offset(0.0F, 16.0F, 0.0F));
		for (int i = 0; i < 4; i++) {
			root.addOrReplaceChild("leg_" + i, CubeListBuilder.create().texOffs(0, 14).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 11.0F, 2.0F),
				PartPose.offsetAndRotation(i % 2 == 0 ? -3.0F : 3.0F, 14.0F, i < 2 ? -3.0F : 3.0F, i < 2 ? -0.42F : 0.42F, 0.0F, i % 2 == 0 ? 0.42F : -0.42F));
		}
		PartDefinition yoke = root.addOrReplaceChild("yoke", CubeListBuilder.create()
			.texOffs(32, 0).addBox(-4.0F, -1.0F, -2.5F, 8.0F, 1.0F, 5.0F)
			.texOffs(8, 14).addBox(-4.0F, -8.0F, -1.5F, 1.0F, 7.0F, 3.0F)
			.texOffs(8, 14).mirror().addBox(3.0F, -8.0F, -1.5F, 1.0F, 7.0F, 3.0F).mirror(false), PartPose.offset(0.0F, 10.0F, 0.0F));
		PartDefinition arm = yoke.addOrReplaceChild("arm", CubeListBuilder.create()
			.texOffs(0, 28).addBox(-2.5F, -2.5F, -4.0F, 5.0F, 5.0F, 8.0F)
			.texOffs(26, 28).addBox(-1.0F, -1.0F, -14.0F, 2.0F, 2.0F, 10.0F)
			.texOffs(18, 14).addBox(-1.5F, -1.5F, -16.0F, 3.0F, 3.0F, 2.0F)
			.texOffs(28, 14).addBox(-1.5F, -4.5F, -3.0F, 3.0F, 2.0F, 3.0F)
			.texOffs(40, 14).addBox(-2.0F, -2.0F, 4.0F, 4.0F, 4.0F, 3.0F), PartPose.offset(0.0F, -6.0F, 0.0F));
		arm.addOrReplaceChild("rope", CubeListBuilder.create().texOffs(0, 42).addBox(-3.0F, -3.0F, -9.0F, 6.0F, 6.0F, 4.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(SparedMachineRenderer.State state) {
		super.setupAnim(state);
		this.yoke.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.arm.xRot = state.xRot * Mth.DEG_TO_RAD;
		this.rope.visible = state.tied;
		if (state.tied) {
			// (straining at it)
			this.arm.zRot = Mth.sin(state.ageInTicks * 0.9F) * 0.03F;
		}
	}
}
