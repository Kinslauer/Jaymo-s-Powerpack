package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.client.mythos.anim.BronzeOwlAnimations;
import com.jaymoskingdoms.creatures.BronzeOwl;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The bronze owl, on Mythos &amp; Mortals' owl model and animations (recovered by {@code tools/recover_mythos_models.py}).
 * Asleep it holds its statue pose; it wakes once; awake it hovers or flies (by its speed), folds to dive and opens out after,
 * flinches when struck, and tumbles as it dies.
 */
public class BronzeOwlModel extends RigModel<BronzeOwl> {
	private final ModelPart head;
	private final KeyframeAnimation statue, wake, hover, fly, dive, recover, fall, hit;

	public BronzeOwlModel(ModelPart root) {
		super(root);
		this.head = part("head");
		this.statue = bake(BronzeOwlAnimations.UNACTIVE);
		this.wake = bake(BronzeOwlAnimations.AWAKE);
		this.hover = bake(BronzeOwlAnimations.FLY_IDLE);
		this.fly = bake(BronzeOwlAnimations.FLY);
		this.dive = bake(BronzeOwlAnimations.DIVE_ATTACK);
		this.recover = bake(BronzeOwlAnimations.DIVE_RECOVER);
		this.fall = bake(BronzeOwlAnimations.FALL);
		this.hit = bake(BronzeOwlAnimations.HIT);
	}

	@Override
	protected void animate(BronzeOwl entity, CreatureRenderState<BronzeOwl> state, float limbSwing, float limbSwingAmount,
		float ageInTicks, float netHeadYaw, float headPitch) {
		if (entity.deathTime > 0) {
			CreatureAnim.loop(this.fall, ageInTicks);
			return;
		}
		if (entity.dormant()) {
			CreatureAnim.loop(this.statue, 0.0F);
			return;
		}
		if (entity.waking()) {
			this.wake.apply(entity.wake, ageInTicks);
			return;
		}
		if (entity.diving()) {
			CreatureAnim.loop(this.dive, ageInTicks);
			return;
		}
		double speed = entity.getDeltaMovement().length();
		float moving = (float)Math.min(1.0, speed / 0.3);
		CreatureAnim.loop(this.hover, ageInTicks, 1.0F, 1.0F - moving);
		CreatureAnim.loop(this.fly, ageInTicks, 1.0F, moving);
		this.recover.apply(entity.recover, ageInTicks);
		this.hit.apply(entity.hit, ageInTicks);
		look(this.head, netHeadYaw, headPitch, 60.0F, 30.0F);
	}
}
