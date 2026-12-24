package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.primal.Cassowary;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;

/** Primal's cassowary, posed as Primal poses it; a chick has a shape and moves of its own. */
final class CassowaryModel extends RigModel<Cassowary> {
	private final boolean young;
	private final ModelPart head;
	private final KeyframeAnimation idle, walk, sitDown, sit, getUp, peck;
	private final KeyframeAnimation run, clawsOut, claws, clawsIn;

	CassowaryModel(ModelPart root, boolean young) {
		super(root);
		this.young = young;
		this.head = this.part("head");
		this.idle = this.bake(young ? CassowaryAnims.Baby.IDLE : CassowaryAnims.Adult.IDLE);
		this.walk = this.bake(young ? CassowaryAnims.Baby.WALK : CassowaryAnims.Adult.WALK);
		this.sitDown = this.bake(young ? CassowaryAnims.Baby.SIT_START : CassowaryAnims.Adult.SIT_START);
		this.sit = this.bake(young ? CassowaryAnims.Baby.SIT : CassowaryAnims.Adult.SIT);
		this.getUp = this.bake(young ? CassowaryAnims.Baby.SIT_END : CassowaryAnims.Adult.SIT_END);
		this.peck = this.bake(young ? CassowaryAnims.Baby.FRUIT_PICK : CassowaryAnims.Adult.FRUIT_PICK);
		this.run = young ? null : this.bake(CassowaryAnims.Adult.RUN);
		this.clawsOut = young ? null : this.bake(CassowaryAnims.Adult.ATTACK_START);
		this.claws = young ? null : this.bake(CassowaryAnims.Adult.ATTACK);
		this.clawsIn = young ? null : this.bake(CassowaryAnims.Adult.ATTACK_END);
	}

	@Override
	protected void animate(Cassowary bird, CreatureRenderState<Cassowary> state, float limbSwing, float limbSwingAmount, float ageInTicks,
		float netHeadYaw, float headPitch) {
		Cassowary.Act act = bird.act();
		if (act != Cassowary.Act.PECKING) {
			look(this.head, netHeadYaw, headPitch, 60.0F, 45.0F);
		}
		if (act != Cassowary.Act.SITTING) {
			if (this.run != null && bird.isSprinting()) {
				this.run.applyWalk(limbSwing, limbSwingAmount, 1.2F, 5.5F);
			} else {
				this.walk.applyWalk(limbSwing, limbSwingAmount, this.young ? 2.0F : 3.0F, 5.5F);
			}
		}
		this.idle.apply(bird.idle, ageInTicks);
		this.peck.apply(bird.peck, ageInTicks);
		this.sitDown.apply(bird.sit.in, ageInTicks);
		this.sit.apply(bird.sit.hold, ageInTicks);
		this.getUp.apply(bird.sit.out, ageInTicks);
		if (this.claws != null) {
			this.clawsOut.apply(bird.claws.in, ageInTicks);
			this.claws.apply(bird.claws.hold, ageInTicks);
			this.clawsIn.apply(bird.claws.out, ageInTicks);
		}
	}
}
