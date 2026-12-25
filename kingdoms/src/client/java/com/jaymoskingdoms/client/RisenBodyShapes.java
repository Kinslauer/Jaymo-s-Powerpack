package com.jaymoskingdoms.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** The risen bodies' pieces ({@link RisenBodyLayer}). Written by kingdoms/tools/gen_risen_bodies.py: change them there. */
final class RisenBodyShapes {
	private RisenBodyShapes() {
	}

	private static PartPose at(float x, float y, float z, float xDegrees, float yDegrees, float zDegrees) {
		return PartPose.offsetAndRotation(x, y, z, (float) Math.toRadians(xDegrees), (float) Math.toRadians(yDegrees), (float) Math.toRadians(zDegrees));
	}

	/** The coffin lid and its ropes, the grave's earth and roots. */
	static ModelPart gravebound() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
			.texOffs(38, 30).addBox(-1.0F, -3.6F, -4.9F, 2.0F, 2.0F, 1.0F),
			PartPose.ZERO);
		PartDefinition cap = head.addOrReplaceChild("cap", CubeListBuilder.create()
			.texOffs(60, 0).addBox(-3.0F, -10.0F, -3.0F, 6.0F, 2.0F, 7.0F, new CubeDeformation(0.4F))
			.texOffs(32, 0).addBox(-4.0F, -9.0F, -4.0F, 6.0F, 1.0F, 8.0F, new CubeDeformation(0.6F)),
			PartPose.ZERO);
		cap.addOrReplaceChild("root0", CubeListBuilder.create()
			.texOffs(70, 9).addBox(0.0F, 0.0F, 0.0F, 1.0F, 7.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(-4.0F, -8.0F, -5.2F, 3.0F, 0.0F, 3.0F));
		cap.addOrReplaceChild("root1", CubeListBuilder.create()
			.texOffs(82, 25).addBox(0.0F, 0.0F, 0.0F, 1.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(-2.4F, -8.0F, -5.2F, 3.0F, 0.0F, -4.0F));
		cap.addOrReplaceChild("root2", CubeListBuilder.create()
			.texOffs(34, 18).addBox(0.0F, 0.0F, 0.0F, 1.0F, 6.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(2.6F, -8.0F, -5.2F, 3.0F, 0.0F, 2.0F));
		cap.addOrReplaceChild("root3", CubeListBuilder.create()
			.texOffs(94, 25).addBox(0.0F, 0.0F, 0.0F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(3.4F, -8.0F, -5.2F, 3.0F, 0.0F, -6.0F));
		cap.addOrReplaceChild("tuft0_0", CubeListBuilder.create()
			.texOffs(84, 18).addBox(-2.0F, 0.0F, -0.5F, 4.0F, 5.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(-1.0F, -15.0F, -1.0F, 0.0F, 45.0F, 0.0F));
		cap.addOrReplaceChild("tuft0_1", CubeListBuilder.create()
			.texOffs(94, 18).addBox(-2.0F, 0.0F, -0.5F, 4.0F, 5.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(-1.0F, -15.0F, -1.0F, 0.0F, -45.0F, 0.0F));
		cap.addOrReplaceChild("tuft1_0", CubeListBuilder.create()
			.texOffs(104, 18).addBox(-1.5F, 0.0F, -0.5F, 3.0F, 5.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(1.8F, -14.4F, 1.5F, 0.0F, 45.0F, 0.0F));
		cap.addOrReplaceChild("tuft1_1", CubeListBuilder.create()
			.texOffs(112, 18).addBox(-1.5F, 0.0F, -0.5F, 3.0F, 5.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(1.8F, -14.4F, 1.5F, 0.0F, -45.0F, 0.0F));
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-5.0F, -1.2F, -3.0F, 10.0F, 3.0F, 6.0F, new CubeDeformation(0.5F, 0.0F, 0.0F))
			.texOffs(96, 9).addBox(-4.4F, 1.6F, -2.6F, 5.0F, 2.0F, 5.0F),
			PartPose.ZERO);
		body.addOrReplaceChild("sheet", CubeListBuilder.create()
			.texOffs(86, 0).addBox(-4.0F, 9.0F, -2.0F, 8.0F, 5.0F, 4.0F, new CubeDeformation(0.3F)),
			PartPose.ZERO);
		PartDefinition lid = body.addOrReplaceChild("lid", CubeListBuilder.create()
			.texOffs(0, 25).addBox(-4.0F, -13.0F, 0.0F, 8.0F, 4.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, 0.2F))
			.texOffs(38, 18).addBox(-5.0F, -9.0F, 0.0F, 10.0F, 5.0F, 1.0F, new CubeDeformation(0.5F, 0.0F, 0.2F))
			.texOffs(20, 9).addBox(-6.0F, -4.0F, 0.0F, 12.0F, 7.0F, 1.0F, new CubeDeformation(0.5F, 0.0F, 0.2F))
			.texOffs(74, 9).addBox(-5.0F, 3.0F, 0.0F, 10.0F, 6.0F, 1.0F, new CubeDeformation(0.5F, 0.0F, 0.2F))
			.texOffs(46, 9).addBox(-4.0F, 9.0F, 0.0F, 8.0F, 7.0F, 1.0F, new CubeDeformation(0.5F, 0.0F, 0.2F))
			.texOffs(98, 25).addBox(-6.0F, -1.8F, 0.9F, 12.0F, 2.0F, 1.0F, new CubeDeformation(0.7F, -0.2F, -0.2F))
			.texOffs(0, 30).addBox(-5.0F, 5.4F, 0.9F, 10.0F, 2.0F, 1.0F, new CubeDeformation(0.7F, -0.2F, -0.2F))
			.texOffs(86, 25).addBox(-1.5F, -8.0F, 0.9F, 3.0F, 3.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.1F)),
			at(0.0F, -1.5F, 4.3F, 5.0F, 0.0F, -6.0F));
		lid.addOrReplaceChild("moss0", CubeListBuilder.create()
			.texOffs(22, 30).addBox(-1.5F, -2.0F, 0.0F, 3.0F, 2.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(-3.0F, 2.5F, 1.1F, 0.0F, 0.0F, 20.0F));
		lid.addOrReplaceChild("moss1", CubeListBuilder.create()
			.texOffs(30, 30).addBox(-1.5F, -2.0F, 0.0F, 3.0F, 2.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.2F)),
			at(2.0F, 7.0F, 1.1F, 0.0F, 0.0F, -25.0F));
		PartDefinition ropes = body.addOrReplaceChild("ropes", CubeListBuilder.create()
			.texOffs(60, 18).addBox(-4.7F, 7.4F, -2.0F, 1.0F, 1.0F, 5.0F)
			.texOffs(72, 18).addBox(3.7F, 8.2F, -2.0F, 1.0F, 1.0F, 5.0F),
			PartPose.ZERO);
		ropes.addOrReplaceChild("rope0", CubeListBuilder.create()
			.texOffs(44, 30).addBox(-6.0F, -0.5F, 0.0F, 12.0F, 1.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.15F)),
			at(0.0F, 5.2F, -2.7F, 0.0F, 0.0F, 38.0F));
		ropes.addOrReplaceChild("rope1", CubeListBuilder.create()
			.texOffs(70, 30).addBox(-4.5F, -0.5F, 0.0F, 9.0F, 1.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.15F)),
			at(0.0F, 8.4F, -2.7F, 0.0F, 0.0F, -8.0F));
		body.addOrReplaceChild("flower", CubeListBuilder.create()
			.texOffs(120, 18).addBox(-1.5F, -5.0F, -0.5F, 3.0F, 5.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(-3.6F, -1.4F, -1.4F, 0.0F, 30.0F, 8.0F));
		root.addOrReplaceChild("right_arm", CubeListBuilder.create()
			.texOffs(18, 25).addBox(-3.0F, -0.5F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.4F, 0.0F, 0.4F))
			.texOffs(34, 25).addBox(-3.0F, 1.8F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.4F, 0.0F, 0.4F))
			.texOffs(50, 25).addBox(-3.0F, 4.1F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.4F, 0.0F, 0.4F))
			.texOffs(66, 25).addBox(-3.0F, 6.4F, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(0.4F, 0.0F, 0.4F)),
			at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		PartDefinition left_arm = root.addOrReplaceChild("left_arm", CubeListBuilder.create()
			.texOffs(18, 18).addBox(-1.0F, -2.6F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.4F, 0.0F, 0.4F)),
			at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_arm.addOrReplaceChild("wrap", CubeListBuilder.create()
			.texOffs(64, 9).addBox(0.0F, 0.0F, 0.0F, 2.0F, 7.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(1.0F, 7.0F, -2.6F, 6.0F, 0.0F, 4.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create()
			.texOffs(0, 9).addBox(-2.0F, 9.0F, -3.0F, 4.0F, 3.0F, 6.0F, new CubeDeformation(0.4F, 0.0F, -0.2F)),
			at(-1.9F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create()
			.texOffs(0, 18).addBox(-2.0F, 10.0F, -3.0F, 4.0F, 2.0F, 5.0F, new CubeDeformation(0.4F, 0.0F, 0.0F)),
			at(1.9F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}

	/** Bare arms and shins, the hung jaw, the spine in the open ribs. */
	static ModelPart starveling() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
			.texOffs(8, 12).addBox(-3.0F, -2.0F, -3.0F, 6.0F, 1.0F, 6.0F)
			.texOffs(34, 0).addBox(-4.0F, -7.0F, 3.6F, 8.0F, 9.0F, 1.0F, new CubeDeformation(0.1F))
			.texOffs(10, 0).addBox(-4.55F, -7.0F, 0.0F, 1.0F, 7.0F, 4.0F)
			.texOffs(20, 0).addBox(3.55F, -7.0F, 1.0F, 1.0F, 8.0F, 3.0F),
			PartPose.ZERO);
		head.addOrReplaceChild("jaw", CubeListBuilder.create()
			.texOffs(4, 25).addBox(-3.0F, 0.0F, -5.2F, 6.0F, 2.0F, 1.0F)
			.texOffs(32, 12).addBox(-3.4F, 0.0F, -4.2F, 1.0F, 2.0F, 5.0F)
			.texOffs(44, 12).addBox(2.4F, 0.0F, -4.2F, 1.0F, 2.0F, 5.0F)
			.texOffs(44, 20).addBox(-2.4F, 1.0F, -4.2F, 5.0F, 1.0F, 4.0F, new CubeDeformation(-0.1F, 0.0F, 0.0F)),
			at(0.0F, -1.1F, 1.0F, 13.0F, 0.0F, -7.0F));
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(28, 0).addBox(-1.0F, 0.0F, 0.6F, 2.0F, 10.0F, 1.0F)
			.texOffs(98, 20).addBox(-2.6F, 3.4F, -0.9F, 2.0F, 3.0F, 2.0F)
			.texOffs(118, 20).addBox(-2.1F, 6.4F, -0.4F, 1.0F, 3.0F, 1.0F)
			.texOffs(24, 20).addBox(-3.6F, 10.0F, -1.6F, 7.0F, 2.0F, 3.0F)
			.texOffs(0, 20).addBox(-4.0F, 9.6F, -2.0F, 8.0F, 1.0F, 4.0F, new CubeDeformation(0.35F)),
			PartPose.ZERO);
		body.addOrReplaceChild("skirt_front", CubeListBuilder.create()
			.texOffs(98, 0).addBox(-1.5F, 0.0F, 0.0F, 5.0F, 8.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(0.0F, 10.4F, -2.3F, -6.0F, 0.0F, 0.0F));
		body.addOrReplaceChild("skirt_back", CubeListBuilder.create()
			.texOffs(52, 0).addBox(-4.0F, 0.0F, 0.0F, 8.0F, 9.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(0.0F, 10.4F, 1.9F, 9.0F, 0.0F, 0.0F));
		body.addOrReplaceChild("skirt_side", CubeListBuilder.create()
			.texOffs(0, 0).addBox(0.0F, 0.0F, -2.0F, 1.0F, 8.0F, 4.0F, new CubeDeformation(-0.45F, 0.0F, 0.0F)),
			at(4.0F, 10.4F, 0.0F, 0.0F, 0.0F, -7.0F));
		body.addOrReplaceChild("sash_end", CubeListBuilder.create()
			.texOffs(76, 12).addBox(-1.0F, 0.0F, 0.0F, 2.0F, 6.0F, 1.0F, new CubeDeformation(0.0F, 0.0F, -0.45F)),
			at(-2.6F, 10.4F, -2.6F, -8.0F, 0.0F, 6.0F));
		root.addOrReplaceChild("right_arm", CubeListBuilder.create()
			.texOffs(62, 20).addBox(-2.4F, -2.0F, -1.5F, 3.0F, 2.0F, 3.0F)
			.texOffs(68, 12).addBox(-1.8F, 0.0F, -1.0F, 2.0F, 5.0F, 2.0F, new CubeDeformation(-0.05F))
			.texOffs(18, 25).addBox(-2.3F, 4.6F, -1.0F, 3.0F, 1.0F, 2.0F)
			.texOffs(82, 12).addBox(-2.2F, 5.6F, -0.5F, 1.0F, 6.0F, 1.0F)
			.texOffs(86, 12).addBox(-0.3F, 5.6F, -0.5F, 1.0F, 6.0F, 1.0F)
			.texOffs(28, 25).addBox(-2.4F, 11.4F, -1.1F, 3.0F, 1.0F, 2.0F)
			.texOffs(106, 20).addBox(-2.5F, 12.4F, -0.9F, 1.0F, 4.0F, 1.0F, new CubeDeformation(-0.05F))
			.texOffs(122, 12).addBox(-1.2F, 12.4F, -1.1F, 1.0F, 5.0F, 1.0F, new CubeDeformation(-0.05F))
			.texOffs(110, 20).addBox(0.1F, 12.4F, -0.8F, 1.0F, 4.0F, 1.0F, new CubeDeformation(-0.05F)),
			at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("left_arm", CubeListBuilder.create()
			.texOffs(70, 0).addBox(-1.0F, -2.0F, -2.0F, 4.0F, 6.0F, 4.0F, new CubeDeformation(0.15F))
			.texOffs(110, 0).addBox(-0.5F, 3.0F, -1.5F, 3.0F, 6.0F, 3.0F, new CubeDeformation(-0.1F))
			.texOffs(74, 20).addBox(-0.5F, 9.0F, -1.5F, 3.0F, 2.0F, 3.0F, new CubeDeformation(-0.05F))
			.texOffs(122, 20).addBox(-0.5F, 11.0F, -1.2F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F))
			.texOffs(114, 20).addBox(0.55F, 11.0F, -1.2F, 1.0F, 4.0F, 1.0F, new CubeDeformation(-0.05F))
			.texOffs(0, 25).addBox(1.6F, 11.0F, -1.2F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F)),
			at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("right_leg", CubeListBuilder.create()
			.texOffs(86, 20).addBox(-1.5F, 3.0F, -1.5F, 3.0F, 2.0F, 3.0F, new CubeDeformation(-0.1F))
			.texOffs(0, 12).addBox(-1.0F, 5.0F, -1.0F, 2.0F, 6.0F, 2.0F, new CubeDeformation(-0.05F))
			.texOffs(90, 12).addBox(-1.5F, 11.0F, -3.0F, 3.0F, 1.0F, 5.0F),
			at(-1.9F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create()
			.texOffs(86, 0).addBox(-1.5F, 4.0F, -1.5F, 3.0F, 7.0F, 3.0F, new CubeDeformation(-0.05F))
			.texOffs(56, 12).addBox(-1.5F, 7.0F, -1.5F, 3.0F, 4.0F, 3.0F, new CubeDeformation(-0.15F))
			.texOffs(106, 12).addBox(-1.5F, 11.0F, -3.0F, 3.0F, 1.0F, 5.0F),
			at(1.9F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}

	/** The helm, tabard, plates and half shield, and what killed it. */
	static ModelPart soldier() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
		head.addOrReplaceChild("helm", CubeListBuilder.create()
			.texOffs(0, 28).addBox(-4.0F, -9.0F, -4.0F, 8.0F, 5.0F, 8.0F, new CubeDeformation(0.55F))
			.texOffs(82, 28).addBox(-3.0F, -11.0F, -3.0F, 6.0F, 2.0F, 6.0F, new CubeDeformation(0.4F))
			.texOffs(0, 55).addBox(-0.5F, -12.2F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(0.2F))
			.texOffs(32, 28).addBox(-4.0F, -5.2F, -4.0F, 8.0F, 1.0F, 8.0F, new CubeDeformation(0.85F, 0.1F, 0.85F))
			.texOffs(88, 49).addBox(-0.5F, -4.6F, -5.2F, 1.0F, 3.0F, 1.0F, new CubeDeformation(0.12F)),
			PartPose.ZERO);
		head.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
		PartDefinition coat = body.addOrReplaceChild("coat", CubeListBuilder.create()
			.texOffs(76, 0).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 11.0F, 4.0F, new CubeDeformation(-0.2F, 0.3F, 0.3F))
			.texOffs(0, 49).addBox(-4.0F, 9.4F, -2.0F, 8.0F, 2.0F, 4.0F, new CubeDeformation(0.5F))
			.texOffs(48, 41).addBox(-3.0F, -1.0F, -2.6F, 6.0F, 2.0F, 5.0F, new CubeDeformation(0.1F)),
			PartPose.ZERO);
		coat.addOrReplaceChild("tab_front", CubeListBuilder.create()
			.texOffs(106, 28).addBox(-4.0F, 0.0F, 0.0F, 8.0F, 7.0F, 1.0F, new CubeDeformation(-0.4F, 0.0F, -0.45F)),
			at(0.0F, 11.0F, -2.6F, -7.0F, 0.0F, 0.0F));
		coat.addOrReplaceChild("tab_back", CubeListBuilder.create()
			.texOffs(64, 28).addBox(-4.0F, 0.0F, 0.0F, 8.0F, 8.0F, 1.0F, new CubeDeformation(-0.4F, 0.0F, -0.45F)),
			at(0.0F, 11.0F, 1.7F, 8.0F, 0.0F, 0.0F));
		body.addOrReplaceChild("spear", CubeListBuilder.create()
			.texOffs(30, 0).addBox(-0.5F, -0.5F, -11.0F, 1.0F, 1.0F, 22.0F, new CubeDeformation(0.15F, 0.15F, 0.0F))
			.texOffs(116, 49).addBox(-1.0F, -1.0F, 11.0F, 2.0F, 2.0F, 1.0F)
			.texOffs(58, 49).addBox(-1.5F, -0.5F, 12.0F, 3.0F, 1.0F, 3.0F, new CubeDeformation(0.0F, -0.2F, 0.0F))
			.texOffs(122, 49).addBox(-0.5F, -0.5F, 15.0F, 1.0F, 1.0F, 2.0F, new CubeDeformation(0.0F, -0.2F, 0.0F)),
			at(0.4F, 4.6F, 0.0F, 14.0F, 16.0F, 0.0F));
		body.addOrReplaceChild("arrow0", CubeListBuilder.create()
			.texOffs(0, 41).addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 7.0F, new CubeDeformation(-0.2F, -0.2F, 0.0F))
			.texOffs(92, 49).addBox(-1.0F, -0.5F, 5.0F, 2.0F, 1.0F, 2.0F, new CubeDeformation(0.0F, -0.45F, 0.3F))
			.texOffs(70, 49).addBox(-0.5F, -1.0F, 5.0F, 1.0F, 2.0F, 2.0F, new CubeDeformation(-0.45F, 0.0F, 0.3F)),
			at(-2.4F, 2.6F, 2.0F, -20.0F, 18.0F, 0.0F));
		body.addOrReplaceChild("arrow1", CubeListBuilder.create()
			.texOffs(16, 41).addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 7.0F, new CubeDeformation(-0.2F, -0.2F, 0.0F))
			.texOffs(100, 49).addBox(-1.0F, -0.5F, 5.0F, 2.0F, 1.0F, 2.0F, new CubeDeformation(0.0F, -0.45F, 0.3F))
			.texOffs(76, 49).addBox(-0.5F, -1.0F, 5.0F, 1.0F, 2.0F, 2.0F, new CubeDeformation(-0.45F, 0.0F, 0.3F)),
			at(2.6F, 7.2F, 2.0F, 14.0F, -12.0F, 0.0F));
		body.addOrReplaceChild("arrow2", CubeListBuilder.create()
			.texOffs(32, 41).addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 7.0F, new CubeDeformation(-0.2F, -0.2F, 0.0F))
			.texOffs(108, 49).addBox(-1.0F, -0.5F, 5.0F, 2.0F, 1.0F, 2.0F, new CubeDeformation(0.0F, -0.45F, 0.3F))
			.texOffs(82, 49).addBox(-0.5F, -1.0F, 5.0F, 1.0F, 2.0F, 2.0F, new CubeDeformation(-0.45F, 0.0F, 0.3F)),
			at(-1.2F, 8.0F, 2.0F, -8.0F, 30.0F, 0.0F));
		PartDefinition right_arm = root.addOrReplaceChild("right_arm", CubeListBuilder.create(), at(-5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_arm.addOrReplaceChild("plate", CubeListBuilder.create()
			.texOffs(70, 41).addBox(-3.0F, -3.0F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.6F, 0.1F, 0.6F))
			.texOffs(24, 49).addBox(-3.0F, -0.4F, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(0.7F, -0.1F, 0.4F)),
			PartPose.ZERO);
		right_arm.addOrReplaceChild("bracer", CubeListBuilder.create()
			.texOffs(86, 41).addBox(-3.0F, 4.0F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.25F)),
			PartPose.ZERO);
		PartDefinition left_arm = root.addOrReplaceChild("left_arm", CubeListBuilder.create(), at(5.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		left_arm.addOrReplaceChild("mail", CubeListBuilder.create()
			.texOffs(102, 41).addBox(-1.0F, -2.4F, -2.0F, 4.0F, 3.0F, 4.0F, new CubeDeformation(0.3F)),
			PartPose.ZERO);
		left_arm.addOrReplaceChild("shield", CubeListBuilder.create()
			.texOffs(0, 0).addBox(0.0F, -7.0F, -7.0F, 1.0F, 14.0F, 14.0F)
			.texOffs(50, 49).addBox(0.8F, -1.5F, -1.5F, 1.0F, 3.0F, 3.0F),
			at(3.3F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		PartDefinition right_leg = root.addOrReplaceChild("right_leg", CubeListBuilder.create(), at(-1.9F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		right_leg.addOrReplaceChild("greave", CubeListBuilder.create()
			.texOffs(40, 49).addBox(-2.0F, 2.0F, -2.5F, 4.0F, 5.0F, 1.0F, new CubeDeformation(0.2F)),
			PartPose.ZERO);
		root.addOrReplaceChild("left_leg", CubeListBuilder.create(), at(1.9F, 12.0F, 0.0F, 0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 128, 64).bakeRoot();
	}
}
