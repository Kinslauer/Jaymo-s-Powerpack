package com.jaymoskingdoms.client.reaped;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.monster.illager.IllagerModel;

/**
 * A reaped illager's body: Conczin's undead illager model from Immersive Pillagers (GPL-3.0, with his permission; Andy's
 * pick 2026-12-24, "Give the Reaper's host his looks and voices"), worn with his skins (64x64,
 * textures/entity/reaped/). An illager's frame with bone showing through its coat, sleeves and trousers and a long coat
 * or robe. It's posed as vanilla's illager is ({@link IllagerModel}: the same parts by name), so it walks, swings, aims
 * and casts the same way, with a quicker, jerkier stride. (Our own bone model before it is painted by
 * kingdoms/tools/gen_reaped.py, which no longer writes the skins.)
 */
final class ReapedModel extends IllagerModel<ReapedClient.State> {
	/** How much quicker its legs and arms swing as it walks than a living illager's. */
	static final float STRIDE = 2.5F;

	ReapedModel(ModelPart root) {
		super(root);
	}

	static LayerDefinition reapedLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 10.0F, 8.0F), PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create().texOffs(32, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 12.0F, 8.0F, new CubeDeformation(0.45F)), PartPose.ZERO);
		head.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(24, 0).addBox(-1.0F, -1.0F, -6.0F, 2.0F, 4.0F, 2.0F), PartPose.offset(0.0F, -2.0F, 0.0F));
		root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(16, 20).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 12.0F, 6.0F)
			.texOffs(0, 38).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 20.0F, 6.0F, new CubeDeformation(0.5F)), PartPose.ZERO);
		PartDefinition arms = root.addOrReplaceChild("arms", CubeListBuilder.create()
			.texOffs(44, 22).addBox(-8.0F, -2.0F, -2.0F, 4.0F, 8.0F, 4.0F)
			.texOffs(40, 38).addBox(-4.0F, 2.0F, -2.0F, 8.0F, 4.0F, 4.0F), PartPose.offsetAndRotation(0.0F, 3.0F, -1.0F, -0.75F, 0.0F, 0.0F));
		arms.addOrReplaceChild("folded_arm_bone", CubeListBuilder.create()
			.texOffs(44, 0).addBox(-0.75F, -6.0F, -1.0F, 1.5F, 12.0F, 2.0F), PartPose.offsetAndRotation(0.0F, 4.0F, 0.0F, 0.0F, 0.0F, (float) Math.PI / 2.0F));
		arms.addOrReplaceChild("left_shoulder", CubeListBuilder.create().texOffs(44, 22).mirror().addBox(4.0F, -2.0F, -2.0F, 4.0F, 8.0F, 4.0F), PartPose.ZERO);
		root.addOrReplaceChild("right_leg", CubeListBuilder.create()
			.texOffs(0, 22).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)
			.texOffs(46, 24).addBox(-0.75F, 2.0F, -1.0F, 1.5F, 12.0F, 2.0F), PartPose.offset(-2.0F, 12.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create()
			.texOffs(0, 22).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)
			.texOffs(46, 24).addBox(-0.75F, 2.0F, -1.0F, 1.5F, 12.0F, 2.0F), PartPose.offset(2.0F, 12.0F, 0.0F));
		root.addOrReplaceChild("right_arm", CubeListBuilder.create()
			.texOffs(40, 46).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F)
			.texOffs(34, 0).addBox(-1.75F, 0.0F, -1.0F, 1.5F, 12.0F, 2.0F), PartPose.offset(-5.0F, 2.0F, 0.0F));
		root.addOrReplaceChild("left_arm", CubeListBuilder.create()
			.texOffs(40, 46).mirror().addBox(-1.0F, -2.0F, -2.0F, 4.0F, 12.0F, 4.0F)
			.texOffs(44, 0).addBox(0.25F, 0.0F, -1.0F, 1.5F, 12.0F, 2.0F), PartPose.offset(5.0F, 2.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(ReapedClient.State state) {
		float speed = state.walkAnimationSpeed;
		state.walkAnimationSpeed *= STRIDE;
		super.setupAnim(state);
		state.walkAnimationSpeed = speed;
	}
}
