package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.starlight.boss.FalseGatekeeper;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * A false Gatekeeper's head, come open: his hood in two halves that swing out from the neck, and the works that were in it. It's his own
 * model with only that on it, so it goes with all his body does. Its picture is made by {@code tools/gen_false_gatekeeper.py}.
 */
final class SplitHood extends TheGatekeeperModel {
	private final ModelPart head, right, left, works;

	SplitHood() {
		super(mesh().bakeRoot());
		this.head = this.root().getChild("root").getChild("body").getChild("head");
		this.right = this.head.getChild("right_half");
		this.left = this.head.getChild("left_half");
		this.works = this.head.getChild("works");
	}

	private static LayerDefinition mesh() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot().addOrReplaceChild("root", CubeListBuilder.create(), PartPose.offset(0.0F, 12.0F, 0.0F));
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		// (nothing on these: they're here for the body's moves to turn)
		body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5.0F, -10.0F, 0.0F)).addOrReplaceChild("left_hand", CubeListBuilder.create(), PartPose.ZERO);
		body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5.0F, -10.0F, 0.0F)).addOrReplaceChild("right_hand", CubeListBuilder.create(), PartPose.ZERO);
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(2.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-2.0F, 0.0F, 0.0F));
		PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, -12.0F, 0.0F));
		// each half hinged at the neck, a little out from the middle
		head.addOrReplaceChild("right_half", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -8.0F, -4.0F, 4.0F, 8.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.offset(-2.0F, 0.0F, 0.0F));
		head.addOrReplaceChild("left_half", CubeListBuilder.create().texOffs(0, 20).addBox(-2.0F, -8.0F, -4.0F, 4.0F, 8.0F, 8.0F, new CubeDeformation(0.6F)), PartPose.offset(2.0F, 0.0F, 0.0F));
		head.addOrReplaceChild("works", CubeListBuilder.create().texOffs(32, 0).addBox(-2.5F, -7.0F, -3.0F, 5.0F, 6.0F, 6.0F)
			.texOffs(32, 16).addBox(-1.5F, -1.0F, -1.5F, 3.0F, 2.0F, 3.0F), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(GatekeeperState state) {
		super.setupAnim(state);
		this.head.visible = true;
		if (state.entity instanceof FalseGatekeeper machine) {
			float t = Math.max(0.0F, state.ageInTicks - machine.brokeAt);
			// flung open past where they stop, and back
			float open = t < 4.0F ? Mth.sin(t / 4.0F * Mth.HALF_PI) * 1.15F : 1.0F + 0.15F * Mth.cos((t - 4.0F) * 0.9F) * (float) Math.exp(-(t - 4.0F) * 0.25F);
			this.right.zRot = -open * 0.95F;
			this.left.zRot = open * 0.8F;
			this.right.xRot = open * 0.12F;
			this.left.xRot = -open * 0.05F;
			this.works.zRot = Mth.sin(state.ageInTicks * 1.9F) * 0.05F;
			this.works.yRot = Mth.sin(state.ageInTicks * 0.7F) * 0.12F;
		}
	}
}
