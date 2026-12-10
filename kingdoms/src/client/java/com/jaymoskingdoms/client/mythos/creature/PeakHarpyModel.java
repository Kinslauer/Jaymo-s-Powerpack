package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.client.mythos.anim.PeakHarpyAnimations;
import com.jaymoskingdoms.creatures.PeakHarpy;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The peak harpy, on Mythos &amp; Mortals' harpy model and animations (recovered by {@code tools/recover_mythos_models.py}).
 * On the ground it stands or walks; in the air it hovers, flies, flies angry at a foe or folds into its dive; take-off,
 * landing, the pull-up out of a dive and a flinch on the ground play once over the rest. Dying, it falls out of the air
 * or slumps where it stood.
 */
public class PeakHarpyModel extends RigModel<PeakHarpy> {
	/** Ticks a dying mob lasts before it is removed (vanilla's). */
	private static final float DEATH_TICKS = 20.0F;

	private final ModelPart head;
	private final KeyframeAnimation idleGround, walk, idleFly, flySprint, flyAngry, dive, diveReturn, takeOff, landing, hit,
		deathGround, deathFalling;

	public PeakHarpyModel(ModelPart root) {
		super(root);
		this.head = part("head");
		this.idleGround = bake(PeakHarpyAnimations.IDLE_GROUND);
		this.walk = bake(PeakHarpyAnimations.WALK);
		this.idleFly = bake(PeakHarpyAnimations.IDLE_FLY);
		this.flySprint = bake(PeakHarpyAnimations.FLY_SPRINT);
		this.flyAngry = bake(PeakHarpyAnimations.FLY_SPRINT_ANGRY);
		this.dive = bake(PeakHarpyAnimations.DIVE_ATTACK);
		this.diveReturn = bake(PeakHarpyAnimations.DIVE_ATTACK_RETURN);
		this.takeOff = bake(PeakHarpyAnimations.TAKE_OFF);
		this.landing = bake(PeakHarpyAnimations.LANDING);
		this.hit = bake(PeakHarpyAnimations.HIT_GROUND);
		this.deathGround = bake(PeakHarpyAnimations.DEATH_GROUND);
		this.deathFalling = bake(PeakHarpyAnimations.DEATH_FALLING);
	}

	@Override
	protected void animate(PeakHarpy entity, CreatureRenderState<PeakHarpy> state, float limbSwing, float limbSwingAmount,
		float ageInTicks, float netHeadYaw, float headPitch) {
		if (entity.deathTime > 0) {
			float progress = Math.min(1.0F, (entity.deathTime + state.partialTick) / DEATH_TICKS);
			if (entity.flying()) {
				CreatureAnim.loop(this.deathFalling, ageInTicks);
			} else {
				CreatureAnim.at(this.deathGround, PeakHarpyAnimations.DEATH_GROUND, progress, 1.0F);
			}
			return;
		}
		if (entity.flying()) {
			if (entity.diving()) {
				CreatureAnim.loop(this.dive, ageInTicks);
			} else {
				// how fast it moves through the air picks between hovering and flying
				double speed = entity.getDeltaMovement().horizontalDistance();
				float moving = (float)Math.min(1.0, speed / 0.3);
				CreatureAnim.loop(this.idleFly, ageInTicks, 1.0F, 1.0F - moving);
				CreatureAnim.loop(entity.getTarget() != null || entity.carrying() ? this.flyAngry : this.flySprint, ageInTicks, 1.0F, moving);
				this.diveReturn.apply(entity.diveReturn, ageInTicks);
				this.takeOff.apply(entity.takeOff, ageInTicks);
			}
		} else {
			this.walk.applyWalk(limbSwing, limbSwingAmount, 2.0F, 2.5F);
			CreatureAnim.loop(this.idleGround, ageInTicks, 1.0F, 1.0F - Math.min(1.0F, limbSwingAmount * 3.0F));
			this.landing.apply(entity.landing, ageInTicks);
			this.hit.apply(entity.hit, ageInTicks);
		}
		look(this.head, netHeadYaw, headPitch, 45.0F, 30.0F);
	}
}
