package com.jaymoskingdoms.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** The skeletons' bodies' pieces ({@link BoneBodyLayer}). Written by kingdoms/tools/gen_bone_bodies.py: change them there. */
final class BoneBodyShapes {
	private BoneBodyShapes() {
	}

	private static PartPose at(float x, float y, float z, float xDegrees, float yDegrees, float zDegrees) {
		return PartPose.offsetAndRotation(x, y, z, (float) Math.toRadians(xDegrees), (float) Math.toRadians(yDegrees), (float) Math.toRadians(zDegrees));
	}

	/** The crust of cave stone, in the three layers it breaks off in, and what grew in the bones. */
	static ModelPart cavegrown() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition head_crust0 = head.addOrReplaceChild("head_crust0", CubeListBuilder.create(), PartPose.ZERO);
		head_crust0.addOrReplaceChild("spike0", CubeListBuilder.create()
			.texOffs(34, 11).addBox(-1.5F, -3.0F, -1.5F, 3.0F, 3.0F, 3.0F)
			.texOffs(102, 11).addBox(-1.0F, -6.0F, -1.0F, 2.0F, 3.0F, 2.0F)
			.texOffs(78, 18).addBox(-0.5F, -8.0F, -0.5F, 1.0F, 2.0F, 1.0F),
			at(-1.8F, -8.0F, 1.0F, -8.0F, 0.0F, -8.0F));
		PartDefinition head_crust1 = head.addOrReplaceChild("head_crust1", CubeListBuilder.create()
			.texOffs(46, 11).addBox(1.6F, -9.0F, 1.6F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.1F)),
			PartPose.ZERO);
		head_crust1.addOrReplaceChild("spike1", CubeListBuilder.create()
			.texOffs(30, 18).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F)
			.texOffs(54, 18).addBox(-0.5F, -5.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(2.0F, -8.0F, -0.5F, 6.0F, 0.0F, 12.0F));
		head.addOrReplaceChild("head_crust2", CubeListBuilder.create()
			.texOffs(72, 0).addBox(-4.0F, -8.0F, 2.0F, 8.0F, 6.0F, 2.0F, new CubeDeformation(0.35F)),
			PartPose.ZERO);
		head.addOrReplaceChild("crystal0", CubeListBuilder.create()
			.texOffs(22, 18).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
			at(2.2F, -3.6F, -3.8F, 62.0F, 0.0F, 18.0F));
		head.addOrReplaceChild("crystal1", CubeListBuilder.create()
			.texOffs(58, 18).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(3.0F, -3.2F, -3.6F, 74.0F, 0.0F, 40.0F));
		head.addOrReplaceChild("crystal2", CubeListBuilder.create()
			.texOffs(62, 18).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(1.4F, -4.4F, -3.6F, 48.0F, 0.0F, -12.0F));
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(24, 0).addBox(-3.0F, 2.0F, -1.5F, 6.0F, 6.0F, 3.0F, new CubeDeformation(0.0F, 0.0F, -0.1F)),
			PartPose.ZERO);
		PartDefinition body_crust0 = body.addOrReplaceChild("body_crust0", CubeListBuilder.create(), PartPose.ZERO);
		body_crust0.addOrReplaceChild("spike2", CubeListBuilder.create()
			.texOffs(58, 11).addBox(-1.5F, -3.0F, -1.5F, 3.0F, 3.0F, 3.0F)
			.texOffs(110, 11).addBox(-1.0F, -6.0F, -1.0F, 2.0F, 3.0F, 2.0F)
			.texOffs(66, 18).addBox(-0.5F, -9.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(-3.0F, 1.5F, 3.0F, -58.0F, 0.0F, -24.0F));
		body_crust0.addOrReplaceChild("spike3", CubeListBuilder.create()
			.texOffs(118, 11).addBox(-1.0F, -3.0F, -1.0F, 2.0F, 3.0F, 2.0F)
			.texOffs(70, 18).addBox(-0.5F, -6.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(3.4F, 1.0F, 3.0F, -50.0F, 0.0F, 30.0F));
		PartDefinition body_crust1 = body.addOrReplaceChild("body_crust1", CubeListBuilder.create()
			.texOffs(12, 11).addBox(-3.5F, 9.4F, -2.0F, 7.0F, 2.0F, 4.0F, new CubeDeformation(0.1F, 0.1F, 0.05F)),
			PartPose.ZERO);
		body_crust1.addOrReplaceChild("spike4", CubeListBuilder.create()
			.texOffs(70, 11).addBox(-1.5F, -3.0F, -1.5F, 3.0F, 3.0F, 3.0F)
			.texOffs(0, 18).addBox(-1.0F, -6.0F, -1.0F, 2.0F, 3.0F, 2.0F)
			.texOffs(26, 18).addBox(-0.5F, -10.0F, -0.5F, 1.0F, 4.0F, 1.0F),
			at(0.6F, 3.0F, 3.0F, -72.0F, 0.0F, 4.0F));
		body_crust1.addOrReplaceChild("spike5", CubeListBuilder.create()
			.texOffs(38, 18).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F)
			.texOffs(82, 18).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 2.0F, 1.0F),
			at(-1.4F, 7.0F, 3.0F, -84.0F, 0.0F, -10.0F));
		body.addOrReplaceChild("body_crust2", CubeListBuilder.create()
			.texOffs(42, 0).addBox(-5.0F, -1.4F, -2.5F, 10.0F, 3.0F, 5.0F, new CubeDeformation(0.2F))
			.texOffs(92, 0).addBox(-3.6F, 1.0F, 1.6F, 7.0F, 6.0F, 2.0F),
			PartPose.ZERO);
		body.addOrReplaceChild("lichen0", CubeListBuilder.create()
			.texOffs(94, 11).addBox(0.0F, 0.0F, 0.0F, 3.0F, 5.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(-4.2F, 1.0F, -2.7F, 4.0F, 0.0F, 0.0F));
		body.addOrReplaceChild("lichen1", CubeListBuilder.create()
			.texOffs(16, 18).addBox(0.0F, 0.0F, 0.0F, 2.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(1.4F, 1.2F, -2.7F, 4.0F, 0.0F, 0.0F));
		PartDefinition right_arm = root.addOrReplaceChild("right_arm", CubeListBuilder.create(), at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_arm.addOrReplaceChild("right_arm_crust1", CubeListBuilder.create()
			.texOffs(82, 11).addBox(-1.5F, -2.6F, -1.5F, 3.0F, 3.0F, 3.0F, new CubeDeformation(0.1F)),
			PartPose.ZERO);
		PartDefinition left_arm = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		PartDefinition left_arm_crust0 = left_arm.addOrReplaceChild("left_arm_crust0", CubeListBuilder.create(), PartPose.ZERO);
		left_arm_crust0.addOrReplaceChild("spike6", CubeListBuilder.create()
			.texOffs(46, 18).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F)
			.texOffs(74, 18).addBox(-0.5F, -5.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(2.0F, 1.0F, 0.0F, 0.0F, 0.0F, 60.0F));
		left_arm.addOrReplaceChild("left_arm_crust2", CubeListBuilder.create()
			.texOffs(110, 0).addBox(-1.6F, -3.0F, -2.0F, 4.0F, 4.0F, 4.0F, new CubeDeformation(0.0F, 0.0F, -0.1F))
			.texOffs(12, 0).addBox(-1.5F, 3.0F, -1.5F, 3.0F, 7.0F, 3.0F),
			PartPose.ZERO);
		left_arm.addOrReplaceChild("lichen2", CubeListBuilder.create()
			.texOffs(8, 18).addBox(0.0F, 0.0F, 0.0F, 3.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(-1.0F, 1.0F, -2.1F, 4.0F, 0.0F, 0.0F));
		PartDefinition right_leg = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), at(-2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_leg.addOrReplaceChild("right_leg_crust0", CubeListBuilder.create()
			.texOffs(0, 11).addBox(-1.5F, 8.0F, -1.5F, 3.0F, 4.0F, 3.0F),
			PartPose.ZERO);
		PartDefinition left_leg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), at(2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_leg.addOrReplaceChild("left_leg_crust1", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-1.5F, 4.0F, -1.5F, 3.0F, 8.0F, 3.0F),
			PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}

	/** What's left of its hair, its insides and its robe. */
	static ModelPart ragbones() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
			.texOffs(0, 12).addBox(0.0F, -8.0F, -1.0F, 4.0F, 2.0F, 5.0F, new CubeDeformation(0.3F))
			.texOffs(102, 12).addBox(-2.0F, -8.6F, 2.0F, 6.0F, 1.0F, 2.0F, new CubeDeformation(0.3F))
			.texOffs(38, 0).addBox(-1.4F, -8.0F, 3.5F, 5.0F, 10.0F, 1.0F, new CubeDeformation(0.1F))
			.texOffs(18, 0).addBox(3.5F, -8.0F, 0.0F, 1.0F, 8.0F, 4.0F)
			.texOffs(118, 12).addBox(-3.1F, -4.1F, -4.4F, 2.0F, 2.0F, 1.0F, new CubeDeformation(-0.2F, -0.2F, -0.1F)),
			PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(42, 12).addBox(-2.4F, 2.0F, -1.0F, 3.0F, 4.0F, 2.0F)
			.texOffs(52, 12).addBox(-0.4F, 6.4F, -1.0F, 3.0F, 4.0F, 2.0F),
			PartPose.ZERO);
		body.addOrReplaceChild("gut0", CubeListBuilder.create()
			.texOffs(70, 12).addBox(0.0F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F),
			at(-1.8F, 10.0F, -1.9F, -8.0F, 0.0F, 6.0F));
		body.addOrReplaceChild("gut1", CubeListBuilder.create()
			.texOffs(82, 12).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 1.0F),
			at(0.8F, 10.4F, -1.9F, -8.0F, 0.0F, -6.0F));
		PartDefinition coat = body.addOrReplaceChild("coat", CubeListBuilder.create()
			.texOffs(68, 0).addBox(0.4F, -0.4F, -2.0F, 4.0F, 5.0F, 4.0F, new CubeDeformation(0.3F))
			.texOffs(0, 0).addBox(-4.0F, 0.0F, 1.6F, 8.0F, 11.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.1F))
			.texOffs(18, 12).addBox(-4.0F, 9.0F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.35F)),
			PartPose.ZERO);
		coat.addOrReplaceChild("coat_front", CubeListBuilder.create()
			.texOffs(96, 0).addBox(-4.0F, 0.0F, 0.0F, 5.0F, 7.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(0.0F, 10.6F, -2.6F, -7.0F, 0.0F, 0.0F));
		coat.addOrReplaceChild("coat_back", CubeListBuilder.create()
			.texOffs(50, 0).addBox(-4.0F, 0.0F, 0.0F, 8.0F, 9.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(0.0F, 10.6F, 1.8F, 9.0F, 0.0F, 0.0F));
		coat.addOrReplaceChild("coat_side", CubeListBuilder.create()
			.texOffs(28, 0).addBox(0.0F, 0.0F, -2.0F, 1.0F, 8.0F, 4.0F, new CubeDeformation(-0.45F, 0.0F, 0.0F)),
			at(3.8F, 10.6F, 0.0F, 0.0F, 0.0F, -7.0F));
		root.addOrReplaceChild("right_arm", CubeListBuilder.create()
			.texOffs(86, 12).addBox(-1.05F, 10.0F, -1.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F))
			.texOffs(90, 12).addBox(0.05F, 10.0F, -0.6F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F)),
			at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		PartDefinition left_arm = root.addOrReplaceChild("left_arm", CubeListBuilder.create()
			.texOffs(74, 12).addBox(-1.0F, 4.0F, -1.0F, 2.0F, 3.0F, 2.0F, new CubeDeformation(0.3F))
			.texOffs(94, 12).addBox(-1.05F, 10.0F, -1.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F))
			.texOffs(98, 12).addBox(0.05F, 10.0F, -0.6F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F)),
			at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_arm.addOrReplaceChild("sleeve", CubeListBuilder.create()
			.texOffs(84, 0).addBox(-1.0F, -2.0F, -1.5F, 3.0F, 6.0F, 3.0F, new CubeDeformation(0.35F)),
			PartPose.ZERO);
		PartDefinition right_leg = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), at(-2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_leg.addOrReplaceChild("hose", CubeListBuilder.create()
			.texOffs(108, 0).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 6.0F, 2.0F, new CubeDeformation(0.5F)),
			PartPose.ZERO);
		root.addOrReplaceChild("left_leg", CubeListBuilder.create()
			.texOffs(62, 12).addBox(-1.0F, 3.0F, -1.0F, 2.0F, 4.0F, 2.0F, new CubeDeformation(0.3F)),
			at(2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}

	/** The crested helm, breastplate, cloak and round shield. */
	static ModelPart bronzeGuard() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition helm = head.addOrReplaceChild("helm", CubeListBuilder.create()
			.texOffs(48, 0).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 4.0F, 8.0F, new CubeDeformation(0.5F))
			.texOffs(0, 26).addBox(-4.0F, -5.2F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.75F))
			.texOffs(62, 26).addBox(-4.5F, -4.8F, -4.6F, 2.0F, 5.0F, 3.0F)
			.texOffs(72, 26).addBox(2.5F, -4.8F, -4.6F, 2.0F, 5.0F, 3.0F)
			.texOffs(6, 42).addBox(-0.5F, -4.4F, -5.1F, 1.0F, 3.0F, 1.0F)
			.texOffs(40, 35).addBox(-4.0F, -4.4F, 2.6F, 8.0F, 4.0F, 2.0F, new CubeDeformation(0.2F)),
			PartPose.ZERO);
		helm.addOrReplaceChild("crest", CubeListBuilder.create()
			.texOffs(104, 0).addBox(-0.5F, -1.0F, -4.5F, 1.0F, 1.0F, 9.0F)
			.texOffs(24, 42).addBox(-0.5F, -3.0F, -4.2F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(10, 42).addBox(-0.5F, -4.0F, -2.8F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(92, 35).addBox(-0.5F, -5.0F, -1.4F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(96, 35).addBox(-0.5F, -5.0F, 0.0F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(100, 35).addBox(-0.5F, -5.0F, 1.4F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(104, 35).addBox(-0.5F, -5.0F, 2.8F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(14, 42).addBox(-0.5F, -4.0F, 4.2F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(98, 26).addBox(-0.5F, -3.4F, 5.0F, 1.0F, 6.0F, 2.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(0.0F, -9.4F, 0.0F, 0.0F, 0.0F, 0.0F));
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition plate = body.addOrReplaceChild("plate", CubeListBuilder.create()
			.texOffs(80, 0).addBox(-4.0F, 0.6F, -2.0F, 8.0F, 8.0F, 4.0F, new CubeDeformation(0.45F))
			.texOffs(16, 35).addBox(-4.0F, 8.6F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.4F))
			.texOffs(32, 26).addBox(-4.5F, -0.6F, -2.8F, 9.0F, 2.0F, 6.0F, new CubeDeformation(0.1F, 0.1F, -0.2F))
			.texOffs(18, 42).addBox(-3.4F, 0.2F, -3.2F, 2.0F, 2.0F, 1.0F),
			PartPose.ZERO);
		plate.addOrReplaceChild("strips_front", CubeListBuilder.create()
			.texOffs(68, 35).addBox(-4.0F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(108, 35).addBox(-2.25F, 0.0F, 0.0F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(72, 35).addBox(-0.5F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(112, 35).addBox(1.25F, 0.0F, 0.0F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(76, 35).addBox(3.0F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F)),
			at(0.0F, 10.4F, -2.7F, -6.0F, 0.0F, 0.0F));
		plate.addOrReplaceChild("strips_back", CubeListBuilder.create()
			.texOffs(116, 35).addBox(-4.0F, 0.0F, 0.0F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(80, 35).addBox(-2.25F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(84, 35).addBox(-0.5F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(120, 35).addBox(1.25F, 0.0F, 0.0F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F))
			.texOffs(88, 35).addBox(3.0F, 0.0F, 0.0F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.25F, 0.0F, -0.3F)),
			at(0.0F, 10.4F, 1.9F, 7.0F, 0.0F, 0.0F));
		plate.addOrReplaceChild("cape", CubeListBuilder.create()
			.texOffs(28, 0).addBox(-4.5F, 0.0F, 0.0F, 9.0F, 19.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.25F)),
			at(0.0F, 0.2F, 2.6F, 11.0F, 0.0F, 0.0F));
		PartDefinition right_arm = root.addOrReplaceChild("right_arm", CubeListBuilder.create(), at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_arm.addOrReplaceChild("right_pauldron", CubeListBuilder.create()
			.texOffs(104, 26).addBox(-2.0F, -2.6F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.1F))
			.texOffs(60, 35).addBox(-1.0F, 5.0F, -1.0F, 2.0F, 4.0F, 2.0F, new CubeDeformation(0.4F)),
			PartPose.ZERO);
		PartDefinition left_arm = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_arm.addOrReplaceChild("left_pauldron", CubeListBuilder.create()
			.texOffs(0, 35).addBox(-2.0F, -2.6F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.1F)),
			PartPose.ZERO);
		left_arm.addOrReplaceChild("shield", CubeListBuilder.create()
			.texOffs(0, 0).addBox(0.0F, -6.5F, -6.5F, 1.0F, 13.0F, 13.0F)
			.texOffs(0, 42).addBox(0.8F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F),
			at(1.6F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		PartDefinition right_leg = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), at(-2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_leg.addOrReplaceChild("right_greave", CubeListBuilder.create()
			.texOffs(82, 26).addBox(-1.0F, 5.0F, -1.0F, 2.0F, 6.0F, 2.0F, new CubeDeformation(0.45F)),
			PartPose.ZERO);
		PartDefinition left_leg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), at(2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_leg.addOrReplaceChild("left_greave", CubeListBuilder.create()
			.texOffs(90, 26).addBox(-1.0F, 5.0F, -1.0F, 2.0F, 6.0F, 2.0F, new CubeDeformation(0.45F)),
			PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}

	/** The stag's skull and antlers, and the hunter's furs. */
	static ModelPart stagbone() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition helm = head.addOrReplaceChild("helm", CubeListBuilder.create()
			.texOffs(22, 0).addBox(-4.0F, -8.0F, -1.0F, 8.0F, 9.0F, 5.0F, new CubeDeformation(0.45F)),
			PartPose.ZERO);
		PartDefinition stag = helm.addOrReplaceChild("stag", CubeListBuilder.create()
			.texOffs(48, 0).addBox(-3.5F, -4.0F, -3.0F, 7.0F, 5.0F, 7.0F)
			.texOffs(0, 15).addBox(-2.5F, -2.6F, -8.0F, 5.0F, 3.0F, 5.0F)
			.texOffs(94, 15).addBox(-1.5F, -2.0F, -10.6F, 3.0F, 2.0F, 3.0F)
			.texOffs(12, 23).addBox(-3.7F, -3.0F, -2.4F, 1.0F, 2.0F, 2.0F)
			.texOffs(18, 23).addBox(2.7F, -3.0F, -2.4F, 1.0F, 2.0F, 2.0F),
			at(0.0F, -7.0F, -1.0F, -6.0F, 0.0F, 0.0F));
		PartDefinition right_antler = stag.addOrReplaceChild("right_antler", CubeListBuilder.create()
			.texOffs(62, 15).addBox(-0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.1F)),
			at(-2.6F, -3.6F, 1.0F, -14.0F, 0.0F, -34.0F));
		PartDefinition right_beam = right_antler.addOrReplaceChild("right_beam", CubeListBuilder.create()
			.texOffs(54, 15).addBox(-0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F),
			at(0.0F, -5.0F, 0.0F, -6.0F, 0.0F, 34.0F));
		right_beam.addOrReplaceChild("right_tine0", CubeListBuilder.create()
			.texOffs(114, 15).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
			at(0.0F, -2.2F, 0.0F, 22.0F, 0.0F, -52.0F));
		right_beam.addOrReplaceChild("right_tine1", CubeListBuilder.create()
			.texOffs(24, 23).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(0.0F, -4.2F, 0.0F, 22.0F, 0.0F, -40.0F));
		right_antler.addOrReplaceChild("right_brow", CubeListBuilder.create()
			.texOffs(118, 15).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
			at(0.0F, -2.4F, 0.0F, 58.0F, 0.0F, 0.0F));
		PartDefinition left_antler = stag.addOrReplaceChild("left_antler", CubeListBuilder.create()
			.texOffs(66, 15).addBox(-0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F, new CubeDeformation(0.1F)),
			at(2.6F, -3.6F, 1.0F, -14.0F, 0.0F, 34.0F));
		PartDefinition left_beam = left_antler.addOrReplaceChild("left_beam", CubeListBuilder.create()
			.texOffs(58, 15).addBox(-0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F),
			at(0.0F, -5.0F, 0.0F, -6.0F, 0.0F, -34.0F));
		left_beam.addOrReplaceChild("left_tine0", CubeListBuilder.create()
			.texOffs(122, 15).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
			at(0.0F, -2.2F, 0.0F, 22.0F, 0.0F, 52.0F));
		left_beam.addOrReplaceChild("left_tine1", CubeListBuilder.create()
			.texOffs(28, 23).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
			at(0.0F, -4.2F, 0.0F, 22.0F, 0.0F, 40.0F));
		left_antler.addOrReplaceChild("left_brow", CubeListBuilder.create()
			.texOffs(0, 23).addBox(-0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F),
			at(0.0F, -2.4F, 0.0F, 58.0F, 0.0F, 0.0F));
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition furs = body.addOrReplaceChild("furs", CubeListBuilder.create()
			.texOffs(92, 0).addBox(-4.5F, -1.0F, -2.5F, 9.0F, 3.0F, 5.0F, new CubeDeformation(0.3F))
			.texOffs(106, 15).addBox(-4.8F, 1.0F, -2.7F, 3.0F, 4.0F, 1.0F)
			.texOffs(4, 23).addBox(1.8F, 1.0F, -2.7F, 3.0F, 3.0F, 1.0F)
			.texOffs(70, 15).addBox(-4.0F, 9.4F, -2.0F, 8.0F, 1.0F, 4.0F, new CubeDeformation(0.4F)),
			PartPose.ZERO);
		furs.addOrReplaceChild("cape", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-5.0F, 0.0F, 0.0F, 10.0F, 14.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.15F)),
			at(0.0F, 1.0F, 2.6F, 8.0F, 0.0F, 0.0F));
		PartDefinition strips_front = furs.addOrReplaceChild("strips_front", CubeListBuilder.create()
			.texOffs(20, 15).addBox(-2.5F, 0.0F, 0.0F, 5.0F, 7.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(0.0F, 10.2F, -2.6F, -6.0F, 0.0F, 0.0F));
		strips_front.addOrReplaceChild("charm0", CubeListBuilder.create()
			.texOffs(32, 23).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.1F)),
			at(-2.6F, 0.0F, -0.6F, 0.0F, 0.0F, -6.0F));
		strips_front.addOrReplaceChild("charm1", CubeListBuilder.create()
			.texOffs(36, 23).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.1F)),
			at(-0.4F, 0.0F, -0.6F, 0.0F, 0.0F, 2.0F));
		strips_front.addOrReplaceChild("charm2", CubeListBuilder.create()
			.texOffs(40, 23).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.1F)),
			at(1.8F, 0.0F, -0.6F, 0.0F, 0.0F, 8.0F));
		furs.addOrReplaceChild("strips_back", CubeListBuilder.create()
			.texOffs(40, 15).addBox(-3.0F, 0.0F, 0.0F, 6.0F, 6.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(0.0F, 10.2F, 1.8F, 7.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("right_arm", CubeListBuilder.create(), at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		PartDefinition left_arm = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_arm.addOrReplaceChild("left_pauldron", CubeListBuilder.create()
			.texOffs(32, 15).addBox(-1.0F, 3.0F, -1.0F, 2.0F, 6.0F, 2.0F, new CubeDeformation(0.35F)),
			PartPose.ZERO);
		PartDefinition right_leg = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), at(-2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_leg.addOrReplaceChild("right_greave", CubeListBuilder.create()
			.texOffs(76, 0).addBox(-1.0F, 5.0F, -1.0F, 2.0F, 7.0F, 2.0F, new CubeDeformation(0.55F)),
			PartPose.ZERO);
		PartDefinition left_leg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), at(2.0F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_leg.addOrReplaceChild("left_greave", CubeListBuilder.create()
			.texOffs(84, 0).addBox(-1.0F, 5.0F, -1.0F, 2.0F, 7.0F, 2.0F, new CubeDeformation(0.55F)),
			PartPose.ZERO);
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}
}
