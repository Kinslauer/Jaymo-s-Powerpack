/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * client/renderer/model/armor/Goat*Model.java and Hoglin*Model.java), GNU General Public License v3: see
 * kitchen/src/main/resources/LICENSE_cold_sweat. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: the eight model classes folded into one file of layer definitions; each part is drawn on a plain
 * HumanoidModel (Fabric's ArmorRenderer copies the wearer's pose onto it) in place of a model class per piece.
 * The boxes, their sizes, offsets, angles and texture places are Cold Sweat's, unchanged.
 */
package com.jaymoskitchen.client.climate.coldsweat;

import com.jaymoskitchen.JaymosKitchen;
import java.util.Set;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/** The worn shapes of the goat fur and hoglin hide pieces ({@link com.jaymoskitchen.climate.ColdSweatGear}). */
final class ColdSweatArmourModels {
	static final ModelLayerLocation GOAT_HELMET = layer("goat_cap"), GOAT_CHESTPLATE = layer("goat_parka"),
		GOAT_LEGGINGS = layer("goat_pants"), GOAT_BOOTS = layer("goat_boots"), HOGLIN_HELMET = layer("hoglin_headpiece"),
		HOGLIN_CHESTPLATE = layer("hoglin_tunic"), HOGLIN_LEGGINGS = layer("hoglin_trousers"), HOGLIN_BOOTS = layer("hoglin_hooves");

	private ColdSweatArmourModels() {
	}

	private static ModelLayerLocation layer(String name) {
		return new ModelLayerLocation(JaymosKitchen.id(name), "main");
	}

	private static MeshDefinition mesh() {
		return HumanoidModel.createMesh(new CubeDeformation(0.0F), 0.0F);
	}

	private static LayerDefinition keep(MeshDefinition mesh, String... parts) {
		mesh.getRoot().retainPartsAndChildren(Set.of(parts));
		return LayerDefinition.create(mesh, 64, 128);
	}

	static LayerDefinition goatHelmet() {
		MeshDefinition mesh = mesh();
		PartDefinition head = mesh.getRoot().getChild("head");
		head.addOrReplaceChild("cap", CubeListBuilder.create().texOffs(16, 80).addBox(-4.0F, -6.5F, -7.0F, 8.0F, 8.0F, 8.0F,
			new CubeDeformation(0.8F)), PartPose.offset(0.0F, -1.5F, 3.0F));
		return keep(mesh, "head");
	}

	static LayerDefinition goatChestplate() {
		MeshDefinition mesh = mesh();
		PartDefinition root = mesh.getRoot();
		float scale = 0.8F;
		root.getChild("body").addOrReplaceChild("chest", CubeListBuilder.create()
			.texOffs(0, 64).addBox(-4.0F, -24.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, 24.0F, 0.0F));
		root.getChild("body").addOrReplaceChild("fluff", CubeListBuilder.create()
			.texOffs(24, 64).addBox(-5.0F, -2.0F, -5.0F, 10.0F, 6.0F, 10.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, 1.0F, 0.0F));
		root.getChild("right_arm").addOrReplaceChild("right_sleeve", CubeListBuilder.create()
			.texOffs(0, 80).addBox(-7.75F, -23.75F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale, scale * 1.5F, scale)),
			PartPose.offset(4.5F, 22.0F, 0.0F));
		root.getChild("left_arm").addOrReplaceChild("left_sleeve", CubeListBuilder.create()
			.texOffs(0, 80).mirror().addBox(8.75F, -23.75F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale, scale * 1.5F, scale)).mirror(false),
			PartPose.offset(-9.5F, 22.0F, 0.0F));
		return keep(mesh, "body", "left_arm", "right_arm");
	}

	/** Cold Sweat's goat and hoglin leggings are one shape on their own textures. */
	static LayerDefinition leggings() {
		MeshDefinition mesh = mesh();
		PartDefinition root = mesh.getRoot();
		float scale = 0.6F;
		root.getChild("body").addOrReplaceChild("waist_armor", CubeListBuilder.create()
			.texOffs(16, 112).addBox(-4.0F, -24.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, 23.75F, 0.0F));
		root.getChild("right_leg").addOrReplaceChild("right_legging", CubeListBuilder.create()
			.texOffs(0, 112).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(-0.1F, 0.0F, 0.0F));
		root.getChild("left_leg").addOrReplaceChild("left_legging", CubeListBuilder.create()
			.texOffs(0, 112).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)).mirror(false),
			PartPose.offset(0.1F, 0.0F, 0.0F));
		return keep(mesh, "body", "left_leg", "right_leg");
	}

	/** The boots: the same shape for goat and hoglin, at their own texture places ({@code u}, {@code v}). */
	static LayerDefinition boots(int u, int v) {
		MeshDefinition mesh = mesh();
		PartDefinition root = mesh.getRoot();
		float scale = 0.8F;
		root.getChild("right_leg").addOrReplaceChild("right_boot", CubeListBuilder.create()
			.texOffs(u, v).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(-0.25F, -0.5F, 0.0F));
		root.getChild("left_leg").addOrReplaceChild("left_boot", CubeListBuilder.create()
			.texOffs(u, v).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)).mirror(false),
			PartPose.offset(0.25F, -0.5F, 0.0F));
		return keep(mesh, "left_leg", "right_leg");
	}

	static LayerDefinition hoglinHelmet() {
		MeshDefinition mesh = mesh();
		PartDefinition head = mesh.getRoot().getChild("head");
		PartDefinition main = head.addOrReplaceChild("main_head", CubeListBuilder.create()
			.texOffs(0, 64).addBox(-7.0F, -14.075F, -5.675F, 2.0F, 8.0F, 2.0F, new CubeDeformation(0.0F))
			.texOffs(0, 64).mirror().addBox(5.0F, -14.075F, -5.675F, 2.0F, 8.0F, 2.0F, new CubeDeformation(0.0F)).mirror(false)
			.texOffs(0, 78).addBox(0.0F, -16.075F, -1.65F, 0.0F, 17.0F, 12.0F, new CubeDeformation(0.0F)),
			PartPose.offsetAndRotation(0.0F, -1.5F, 3.0F, 0.3927F, 0.0F, 0.0F));
		main.addOrReplaceChild("left_ear", CubeListBuilder.create()
			.texOffs(0, 107).addBox(0.0F, -0.5F, -1.5F, 5.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)),
			PartPose.offsetAndRotation(5.0F, -10.575F, 2.85F, 0.0F, 0.0F, 0.6981F));
		main.addOrReplaceChild("right_ear", CubeListBuilder.create()
			.texOffs(0, 107).mirror().addBox(-5.0F, -0.5F, -1.5F, 5.0F, 1.0F, 3.0F, new CubeDeformation(0.0F)).mirror(false),
			PartPose.offsetAndRotation(-5.0F, -10.575F, 2.85F, 0.0F, 0.0F, -0.6981F));
		main.addOrReplaceChild("headpiece", CubeListBuilder.create()
			.texOffs(0, 64).addBox(-5.0F, -6.5F, -1.5F, 10.0F, 13.0F, 13.0F, new CubeDeformation(0.0F)),
			PartPose.offsetAndRotation(0.0F, -9.5717F, -2.1651F, -1.5708F, 0.0F, 0.0F));
		return keep(mesh, "head");
	}

	static LayerDefinition hoglinChestplate() {
		MeshDefinition mesh = mesh();
		PartDefinition root = mesh.getRoot();
		float scale = 0.8F;
		root.getChild("body").addOrReplaceChild("chest", CubeListBuilder.create()
			.texOffs(0, 112).addBox(-4.0F, -24.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, 24.0F, 0.0F));
		PartDefinition right = root.getChild("right_arm").addOrReplaceChild("right_armor", CubeListBuilder.create(), PartPose.offset(-3.5F, 0.0F, 0.0F));
		right.addOrReplaceChild("right_sleeve", CubeListBuilder.create()
			.texOffs(24, 112).addBox(-7.75F, -23.75F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale, scale * 1.5F, scale))
			.texOffs(2, 90).addBox(-11.0F, -28.0F, 0.0F, 7.0F, 6.0F, 0.0F, new CubeDeformation(scale, scale, 0.0F)),
			PartPose.offset(8.25F, 22.0F, 0.0F));
		PartDefinition left = root.getChild("left_arm").addOrReplaceChild("left_armor", CubeListBuilder.create(), PartPose.offset(3.5F, 0.0F, 0.0F));
		left.addOrReplaceChild("left_sleeve", CubeListBuilder.create()
			.texOffs(24, 112).mirror().addBox(8.75F, -23.75F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale, scale * 1.5F, scale)).mirror(false)
			.texOffs(2, 90).mirror().addBox(9.0F, -28.0F, 0.0F, 7.0F, 6.0F, 0.0F, new CubeDeformation(scale, scale, 0.0F)).mirror(false),
			PartPose.offset(-13.25F, 22.0F, 0.0F));
		return keep(mesh, "body", "left_arm", "right_arm");
	}
}
