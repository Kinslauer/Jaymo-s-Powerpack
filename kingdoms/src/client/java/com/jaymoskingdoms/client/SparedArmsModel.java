package com.jaymoskingdoms.client;

import com.jaymoskingdoms.spared.SparedArms;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * The dead inventor's arms (our own): a plate that's bolted between somebody's shoulders, and out of it four long arms of three lengths
 * each. The two lower ones reach down to the floor and walk; the two upper ones arch over his shoulders with a three-fingered claw on
 * each. Texture 64x64, painted by {@code kingdoms/tools/gen_spared_things.py}, which knows these boxes.
 */
final class SparedArmsModel extends EntityModel<SparedArmsRenderer.State> {
	/** How high the plate is over the floor (pixels), and how long each length of an arm is. */
	private static final float HIGH = 30.0F, UPPER = 14.0F, LOWER = 17.0F;
	private final ModelPart back;
	private final ModelPart[] arms = new ModelPart[4], elbows = new ModelPart[4];

	SparedArmsModel(ModelPart root) {
		super(root);
		this.back = root.getChild("back");
		for (int i = 0; i < 4; i++) {
			this.arms[i] = this.back.getChild("arm_" + i);
			this.elbows[i] = this.arms[i].getChild("elbow");
		}
	}

	static LayerDefinition createBodyLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition back = mesh.getRoot().addOrReplaceChild("back", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-3.0F, -5.0F, -1.0F, 6.0F, 10.0F, 2.0F)
			.texOffs(16, 0).addBox(-1.5F, -2.0F, 1.0F, 3.0F, 4.0F, 2.0F), PartPose.offset(0.0F, 24.0F - HIGH, 2.5F));
		for (int i = 0; i < 4; i++) {
			boolean fights = i > 1;
			PartDefinition arm = back.addOrReplaceChild("arm_" + i, CubeListBuilder.create()
				.texOffs(26, 0).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F)
				.texOffs(0, 12).addBox(-1.0F, 0.0F, -1.0F, 2.0F, UPPER, 2.0F), PartPose.offset(i % 2 == 0 ? -2.5F : 2.5F, fights ? -3.5F : 3.0F, 1.0F));
			PartDefinition elbow = arm.addOrReplaceChild("elbow", CubeListBuilder.create()
				.texOffs(26, 0).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F)
				.texOffs(8, 12).addBox(-0.8F, 0.0F, -0.8F, 1.6F, LOWER - 2.0F, 1.6F), PartPose.offset(0.0F, UPPER, 0.0F));
			if (fights) {
				PartDefinition claw = elbow.addOrReplaceChild("claw", CubeListBuilder.create().texOffs(38, 0).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 2.0F, 3.0F), PartPose.offset(0.0F, LOWER - 2.0F, 0.0F));
				for (int f = 0; f < 3; f++) {
					double turn = Math.PI * 2.0 * f / 3.0;
					claw.addOrReplaceChild("finger_" + f, CubeListBuilder.create().texOffs(50, 0).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 5.0F, 1.0F),
						PartPose.offsetAndRotation((float) Math.sin(turn) * 1.2F, 1.5F, (float) Math.cos(turn) * 1.2F, (float) Math.cos(turn) * 0.35F, 0.0F, (float) -Math.sin(turn) * 0.35F));
				}
			} else {
				elbow.addOrReplaceChild("foot", CubeListBuilder.create().texOffs(16, 8).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 2.0F, 3.0F), PartPose.offset(0.0F, LOWER - 2.0F, 0.0F));
			}
		}
		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void setupAnim(SparedArmsRenderer.State state) {
		super.setupAnim(state);
		float walk = state.walkAnimationPos * 0.7F, much = Math.min(1.0F, state.walkAnimationSpeed * 1.6F), sway = Mth.sin(state.ageInTicks * 0.08F);
		for (int i = 0; i < 2; i++) {
			float side = i == 0 ? 1.0F : -1.0F, step = Mth.cos(walk + (i == 0 ? 0.0F : Mth.PI));
			// (out to the side and down to the floor: the elbow stands higher than he does)
			this.arms[i].zRot = side * (1.95F + 0.05F * sway);
			this.arms[i].xRot = -0.3F + step * 0.5F * much;
			this.elbows[i].zRot = side * -1.95F;
			this.elbows[i].xRot = 0.35F - step * 0.35F * much - Math.max(0.0F, step) * 0.3F * much;
		}
		// the two that fight, by what they're at: 0 to 1 as it comes on
		float on = Mth.clamp((state.ageInTicks - state.since) / 5.0F, 0.0F, 1.0F);
		for (int i = 2; i < 4; i++) {
			float side = i == 2 ? 1.0F : -1.0F;
			float[] idle = {2.5F + 0.06F * sway, side * (0.55F + 0.05F * sway), -1.9F, 0.0F}, to = switch (state.doing) {
				case SparedArms.DRAWN -> new float[] {2.9F, side * 1.35F, -0.9F, side * 0.5F};
				case SparedArms.SWUNG -> new float[] {1.5F, side * -0.5F, -0.25F, side * -0.5F};
				case SparedArms.REACHING -> i == 2 ? new float[] {3.3F, side * 0.5F, -2.4F, 0.0F} : idle;
				default -> idle;
			}, from = state.doing == SparedArms.SWUNG ? new float[] {2.9F, side * 1.35F, -0.9F, side * 0.5F} : idle;
			this.arms[i].xRot = -Mth.lerp(on, from[0], to[0]);
			this.arms[i].zRot = Mth.lerp(on, from[1], to[1]);
			this.elbows[i].xRot = -Mth.lerp(on, from[2], to[2]);
			this.elbows[i].zRot = Mth.lerp(on, from[3], to[3]);
		}
		this.back.y += sway * 0.7F;
	}
}
