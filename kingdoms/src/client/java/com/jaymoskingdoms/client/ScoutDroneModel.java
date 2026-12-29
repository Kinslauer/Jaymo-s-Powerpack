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
 * The realms' scout drone (our own): a riveted brass body with one glass eye, an iron arm out to each side with a rotor
 * turning over it, and a red pennon behind. Texture 64x32, painted by {@code tools/gen_scout_drone.py}, which knows these boxes.
 */
final class ScoutDroneModel extends EntityModel<ScoutDroneRenderer.State> {
	/** How fast the rotors turn (radians a tick), and how far the body leans into its flight. */
	private static final float SPIN = 1.9F, LEAN = 0.5F;

	private final ModelPart body, rightRotor, leftRotor;

	ScoutDroneModel(ModelPart root) {
		super(root);
		this.body = root.getChild("body");
		this.rightRotor = this.body.getChild("right_rotor");
		this.leftRotor = this.body.getChild("left_rotor");
	}

	static LayerDefinition createBodyLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-3.0F, -2.5F, -3.5F, 6.0F, 5.0F, 7.0F)
			.texOffs(0, 12).addBox(-1.5F, -1.5F, -5.5F, 3.0F, 3.0F, 2.0F)
			.texOffs(10, 12).addBox(-2.0F, -3.5F, -2.0F, 4.0F, 1.0F, 4.0F)
			.texOffs(0, 17).addBox(-8.0F, -1.5F, -0.5F, 5.0F, 1.0F, 1.0F)
			.texOffs(0, 17).mirror().addBox(3.0F, -1.5F, -0.5F, 5.0F, 1.0F, 1.0F).mirror(false)
			.texOffs(26, 0).addBox(-8.0F, -3.5F, -0.5F, 1.0F, 2.0F, 1.0F)
			.texOffs(26, 0).addBox(7.0F, -3.5F, -0.5F, 1.0F, 2.0F, 1.0F)
			.texOffs(32, 0).addBox(0.0F, -3.0F, 3.5F, 0.0F, 4.0F, 4.0F), PartPose.offset(0.0F, 20.5F, 0.0F));
		CubeListBuilder rotor = CubeListBuilder.create().texOffs(0, 19).addBox(-3.5F, 0.0F, -3.5F, 7.0F, 0.0F, 7.0F);
		body.addOrReplaceChild("right_rotor", rotor, PartPose.offset(-7.5F, -3.6F, 0.0F));
		body.addOrReplaceChild("left_rotor", rotor, PartPose.offset(7.5F, -3.6F, 0.0F));
		return LayerDefinition.create(mesh, 64, 32);
	}

	@Override
	public void setupAnim(ScoutDroneRenderer.State state) {
		super.setupAnim(state);
		if (state.down) {
			this.body.zRot = 0.5F + state.ageInTicks * 0.3F;
			this.body.xRot = 0.4F;
			return;
		}
		this.rightRotor.yRot = state.ageInTicks * SPIN;
		this.leftRotor.yRot = -state.ageInTicks * SPIN;
		this.body.y += Mth.sin(state.ageInTicks * 0.13F) * 0.6F;
		this.body.xRot = Math.min(state.speed * LEAN, 0.5F);
	}
}
