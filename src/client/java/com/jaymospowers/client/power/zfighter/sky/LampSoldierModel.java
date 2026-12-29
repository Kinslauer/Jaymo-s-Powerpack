package com.jaymospowers.client.power.zfighter.sky;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.util.Mth;

/**
 * The Parthenon's soldier ({@code textures/entity/lamp_soldier.png}, 128x64), our own: scrap on two legs, one lamp for a face, a claw to
 * each arm. Pixels, y down, its feet at y 24, facing -z. tools/gen_parthenon_roots.py writes the cube table and paints the sheet, so
 * change the shape there.
 */
final class LampSoldierModel extends EntityModel<LampSoldierRenderer.State> {
	/** Where each part turns: {name, x, y, z}. */
	private static final Object[][] PIVOTS = {
		{"body", 0F, 0F, 0F}, {"head", 0F, -2F, 0F}, {"right_arm", -6.5F, -0.5F, 0F}, {"left_arm", 6.5F, -0.5F, 0F},
		{"right_leg", -2.4F, 10F, 0F}, {"left_leg", 2.4F, 10F, 0F},
	};
	/** {part, u, v, x, y, z, w, h, d}. */
	private static final Object[][] CUBES = {
		// cubes:start
		{"body", 0, 0, -5.5F, -2F, -3.5F, 11F, 8F, 7F},
		{"body", 36, 0, -4F, 7F, -2F, 8F, 4F, 4F},
		{"body", 0, 15, -2F, 5.5F, -1.5F, 4F, 2F, 3F},
		{"body", 60, 0, -3F, -4F, 3.5F, 6F, 9F, 4F},
		{"body", 80, 0, -5F, -0.5F, -4.2F, 5F, 4F, 1F},
		{"body", 80, 6, 3.4F, -5F, 2.2F, 1F, 5F, 1F},
		{"head", 0, 20, -1F, -2F, -1F, 2F, 2F, 2F},
		{"head", 14, 15, -3F, -8F, -3.5F, 6F, 6F, 7F},
		{"head", 40, 13, -4F, -9F, -5F, 8F, 1F, 8F},
		{"head", 72, 13, -2F, -7F, -4.5F, 4F, 4F, 1F},
		{"right_arm", 0, 28, -3F, -1.5F, -2F, 4F, 4F, 4F},
		{"right_arm", 16, 28, -2F, 2.5F, -1F, 2F, 6F, 2F},
		{"right_arm", 24, 28, -2.5F, 8F, -2F, 3F, 8F, 4F},
		{"right_arm", 38, 28, -2.5F, 16F, -2.5F, 1F, 3F, 5F},
		{"right_arm", 38, 28, -0.5F, 16F, -2.5F, 1F, 3F, 5F},
		{"left_arm", 52, 28, -1F, -1.5F, -2F, 4F, 4F, 4F},
		{"left_arm", 16, 28, 0F, 2.5F, -1F, 2F, 6F, 2F},
		{"left_arm", 68, 28, -0.5F, 8F, -2F, 3F, 8F, 4F},
		{"left_arm", 38, 28, -0.5F, 16F, -2.5F, 1F, 3F, 5F},
		{"left_arm", 38, 28, 1.5F, 16F, -2.5F, 1F, 3F, 5F},
		{"right_leg", 84, 28, -1.5F, 0F, -1.5F, 3F, 7F, 3F},
		{"right_leg", 0, 42, -2F, 6F, -2F, 4F, 6F, 4F},
		{"right_leg", 16, 42, -2F, 12F, -4F, 4F, 2F, 6F},
		{"left_leg", 84, 28, -1.5F, 0F, -1.5F, 3F, 7F, 3F},
		{"left_leg", 36, 42, -2F, 6F, -2F, 4F, 6F, 4F},
		{"left_leg", 16, 42, -2F, 12F, -4F, 4F, 2F, 6F},
		// cubes:end
	};

	private final ModelPart body, head, rightArm, leftArm, rightLeg, leftLeg;

	private LampSoldierModel(ModelPart root) {
		super(root);
		this.body = root.getChild("body");
		this.head = root.getChild("head");
		this.rightArm = root.getChild("right_arm");
		this.leftArm = root.getChild("left_arm");
		this.rightLeg = root.getChild("right_leg");
		this.leftLeg = root.getChild("left_leg");
	}

	static LampSoldierModel make() {
		Map<String, CubeListBuilder> cubes = new HashMap<>();
		for (Object[] c : CUBES) {
			cubes.computeIfAbsent((String) c[0], k -> CubeListBuilder.create()).texOffs((Integer) c[1], (Integer) c[2])
				.addBox((Float) c[3], (Float) c[4], (Float) c[5], (Float) c[6], (Float) c[7], (Float) c[8]);
		}
		MeshDefinition mesh = new MeshDefinition();
		for (Object[] p : PIVOTS) {
			mesh.getRoot().addOrReplaceChild((String) p[0], cubes.get((String) p[0]), PartPose.offset((Float) p[1], (Float) p[2], (Float) p[3]));
		}
		return new LampSoldierModel(LayerDefinition.create(mesh, 128, 64).bakeRoot());
	}

	@Override
	public void setupAnim(LampSoldierRenderer.State state) {
		super.setupAnim(state);
		this.head.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot = state.xRot * Mth.DEG_TO_RAD;
		float speed = Math.min(state.walkAnimationSpeed, 1.0F), step = state.walkAnimationPos * 0.62F;
		this.rightLeg.xRot = Mth.cos(step) * 0.9F * speed;
		this.leftLeg.xRot = Mth.cos(step + Mth.PI) * 0.9F * speed;
		// (its arms hang and knock about; after somebody, they're held out)
		float idle = Mth.sin(state.ageInTicks * 0.06F) * 0.04F, reach = state.called ? -0.9F : 0.0F;
		this.rightArm.xRot = reach + idle + Mth.cos(step + Mth.PI) * 0.6F * speed;
		this.leftArm.xRot = reach * 0.8F - idle + Mth.cos(step) * 0.6F * speed;
		this.rightArm.zRot = 0.06F + idle;
		this.leftArm.zRot = -0.06F - idle;
		// a blow: both claws up and down
		if (state.attack > 0.0F) {
			float swing = Mth.sin(state.attack * Mth.PI);
			this.rightArm.xRot -= swing * 1.5F;
			this.leftArm.xRot -= swing * 1.1F;
			this.body.xRot = swing * 0.12F;
		}
		this.body.zRot = Mth.cos(step) * 0.04F * speed;
	}
}
