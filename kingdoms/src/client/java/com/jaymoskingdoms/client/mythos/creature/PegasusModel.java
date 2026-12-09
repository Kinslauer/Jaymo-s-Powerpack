package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.client.mythos.anim.PegasusAnimations;
import com.jaymoskingdoms.equestrian.Pegasus;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The pegasus, on Mythos &amp; Mortals' pegasus model and animations (recovered by {@code tools/recover_mythos_models.py}).
 * On the ground it stands, walks or gallops by its pace; on its wings it hovers, flies or races by its speed, beats up as
 * it takes off and folds as it lands, and it goes down as it dies. Its saddle, bridle and armour are cubes of the same
 * model, drawn with their own skins ({@link PegasusRenderer}).
 */
public class PegasusModel extends RigModel<Pegasus> {
	/** How long its death lasts (ticks, vanilla's). */
	static final float DEATH_TICKS = 20.0F;
	private final ModelPart head;
	private final KeyframeAnimation idle, walk, sprint, flyIdle, fly, flySprint, landing, takeOff, death, fall;

	public PegasusModel(ModelPart root) {
		super(root);
		this.head = part("head");
		this.idle = bake(PegasusAnimations.IDLE);
		this.walk = bake(PegasusAnimations.WALK);
		this.sprint = bake(PegasusAnimations.SPRINT);
		this.flyIdle = bake(PegasusAnimations.FLY_IDLE);
		this.fly = bake(PegasusAnimations.FLY);
		this.flySprint = bake(PegasusAnimations.FLY_SPRINT);
		this.landing = bake(PegasusAnimations.LANDING);
		this.takeOff = bake(PegasusAnimations.TAKE_OFF);
		this.death = bake(PegasusAnimations.DEATH);
		this.fall = bake(PegasusAnimations.FALL);
	}

	@Override
	protected void animate(Pegasus entity, CreatureRenderState<Pegasus> state, float limbSwing, float limbSwingAmount,
		float ageInTicks, float netHeadYaw, float headPitch) {
		if (entity.deathTime > 0) {
			if (entity.onGround()) {
				CreatureAnim.at(this.death, PegasusAnimations.DEATH, (entity.deathTime + state.partialTick) / DEATH_TICKS, 1.0F);
			} else {
				CreatureAnim.loop(this.fall, ageInTicks);
			}
			return;
		}
		double speed = entity.getDeltaMovement().horizontalDistance();
		if (entity.flying()) {
			// hovering, flying, racing: by its speed through the air
			float moving = (float)Math.min(1.0, speed / 0.3);
			float racing = (float)Math.max(0.0, Math.min(1.0, (speed - 0.45) / 0.4));
			CreatureAnim.loop(this.flyIdle, ageInTicks, 1.0F, 1.0F - moving);
			CreatureAnim.loop(this.fly, ageInTicks, 1.0F, moving * (1.0F - racing));
			CreatureAnim.loop(this.flySprint, ageInTicks, 1.0F, racing);
			this.takeOff.apply(entity.takeOff, ageInTicks);
		} else if (!entity.onGround() && !entity.isInWater()) {
			CreatureAnim.loop(this.fall, ageInTicks);
		} else {
			// standing, walking, galloping: by how fast its legs go
			float going = Math.min(1.0F, limbSwingAmount * 2.0F);
			float galloping = (float)Math.max(0.0, Math.min(1.0, (speed - 0.18) / 0.15));
			CreatureAnim.loop(this.idle, ageInTicks, 1.0F, 1.0F - going);
			this.walk.applyWalk(limbSwing, limbSwingAmount * (1.0F - galloping), 1.0F, 2.0F);
			this.sprint.applyWalk(limbSwing, limbSwingAmount * galloping, 1.0F, 2.0F);
			this.landing.apply(entity.landing, ageInTicks);
		}
		look(this.head, netHeadYaw, headPitch, 30.0F, 25.0F);
	}
}
