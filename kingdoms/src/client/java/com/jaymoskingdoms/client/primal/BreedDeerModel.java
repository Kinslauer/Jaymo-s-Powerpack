package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.primal.BreedDeer;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Primal's deer, posed as Primal poses it: grown or young, each on its own shape and moves. */
final class BreedDeerModel extends RigModel<BreedDeer> {
	/** How steeply its body follows a leap (degrees for each block a tick up or down), at most. */
	private static final float LEAP_PITCH = 80.0F, LEAP_MOST = 70.0F;

	private final boolean young;
	private final ModelPart deer, head;
	private final ModelPart leftAntler, rightAntler;
	private final KeyframeAnimation idle, walk, run, leap, eat, look;

	BreedDeerModel(ModelPart root, boolean young) {
		super(root);
		this.young = young;
		this.deer = this.part("deer");
		this.head = this.part("head");
		this.leftAntler = young ? null : this.part("left_antler");
		this.rightAntler = young ? null : this.part("right_antler");
		this.idle = this.bake(young ? DeerAnims.Baby.IDLE : DeerAnims.Adult.IDLE);
		this.walk = this.bake(young ? DeerAnims.Baby.WALK : DeerAnims.Adult.WALK);
		this.run = this.bake(young ? DeerAnims.Baby.RUN : DeerAnims.Adult.RUN);
		this.leap = this.bake(young ? DeerAnims.Baby.JUMP : DeerAnims.Adult.JUMP);
		this.eat = this.bake(young ? DeerAnims.Baby.EAT : DeerAnims.Adult.EAT);
		this.look = this.bake(young ? DeerAnims.Baby.LOOK : DeerAnims.Adult.LOOK);
	}

	@Override
	protected void animate(BreedDeer entity, CreatureRenderState<BreedDeer> state, float limbSwing, float limbSwingAmount, float ageInTicks,
		float netHeadYaw, float headPitch) {
		if (!this.young) {
			this.leftAntler.visible = entity.leftAntler();
			this.rightAntler.visible = entity.rightAntler();
		}
		look(this.head, netHeadYaw, headPitch, 45.0F, 40.0F);
		boolean leaping = entity.leaping(), sprinting = entity.isSprinting();
		if (state.isInWater) {
			this.walk.apply((long) (ageInTicks * 50.0F), 1.0F);
		} else {
			if (!leaping) {
				if (sprinting) {
					this.run.applyWalk(limbSwing, limbSwingAmount, this.young ? 0.6F : 1.5F, this.young ? 2.5F : 5.5F);
				} else {
					this.walk.applyWalk(limbSwing, limbSwingAmount, this.young ? 2.0F : 4.0F, 5.5F);
				}
			}
			this.idle.apply((long) (ageInTicks * 50.0F), 1.0F);
		}
		if (leaping) {
			this.deer.xRot += Mth.clamp((float) -entity.getDeltaMovement().y * LEAP_PITCH, -LEAP_MOST, LEAP_MOST) * Mth.DEG_TO_RAD;
			this.leap.apply(entity.leapAnim, ageInTicks);
		}
		if (!sprinting) {
			this.eat.apply(entity.eatAnim, ageInTicks);
			this.look.apply(entity.lookAnim, ageInTicks);
		}
	}
}
