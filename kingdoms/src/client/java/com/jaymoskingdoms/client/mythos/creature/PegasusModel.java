package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.client.mythos.anim.PegasusAnimations;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.equestrian.Pegasus;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The pegasus, on Mythos &amp; Mortals' pegasus model and animations (recovered by {@code tools/recover_mythos_models.py}).
 * On the ground it stands, walks or gallops by its pace; on its wings it hovers, flies or races by its speed, beats up as
 * it takes off and folds as it lands, and it goes down as it dies. On foot its wings shut along its sides, with a stretch now
 * and then (Mythos holds them half open). Its saddle, bridle and armour are cubes of the same
 * model, drawn with their own skins ({@link PegasusRenderer}).
 */
public class PegasusModel extends RigModel<Pegasus> {
	/** How long its death lasts (ticks, vanilla's). */
	static final float DEATH_TICKS = 20.0F;
	/** On foot: how wide a shut wing's two parts are kept (the short one forward along the shoulder, the long one back over the flank). */
	private static final float INNER_WIDTH = 0.85F, OUTER_WIDTH = 0.66F;
	/** From the joint at the shoulder to the one between a wing's two parts (pixels). */
	private static final float INNER_LENGTH = 11.0F;
	/** Ticks to shut its wings as it lands, and to have them free as it leaves the ground. */
	private static final float FOLD = 12.0F, UNFOLD = 4.0F;
	private static final WingMoves.Ease SHUT = new WingMoves.Ease();
	private final ModelPart head, leftWing, leftWingTip, rightWing, rightWingTip;
	private final KeyframeAnimation idle, walk, sprint, flyIdle, fly, flySprint, landing, takeOff, death, fall;

	public PegasusModel(ModelPart root) {
		super(root);
		this.head = part("head");
		this.leftWing = part("wing2");
		this.leftWingTip = part("wing5");
		this.rightWing = part("wing3");
		this.rightWingTip = part("wing4");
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
		boolean foot = !entity.flying() && (entity.onGround() || entity.isInWater());
		float shut = WingMoves.smooth(SHUT.to(entity.getId(), ageInTicks, foot ? 1.0F : 0.0F, FOLD, UNFOLD));
		if (shut > 0.0F) {
			if (limbSwingAmount < 0.05F && !entity.isVehicle()) {
				shut *= 1.0F - WingMoves.stretch(entity.getId(), ageInTicks);
			}
			float breath = (float)HeldWings.breath(ageInTicks, entity.getId());
			fold(this.leftWing, this.leftWingTip, 1.0F, breath, shut);
			fold(this.rightWing, this.rightWingTip, -1.0F, breath, shut);
		}
		look(this.head, netHeadYaw, headPitch, 30.0F, 25.0F);
	}

	/** Lays one wing ({@code side} 1 or -1) along the body, {@code shut} of the way (0-1) from where its animation has it. */
	static void fold(ModelPart inner, ModelPart outer, float side, float breath, float shut) {
		Vector3f along = new Vector3f(side * (0.16F + 0.015F * breath), 0.10F, -1.0F).normalize();
		Matrix3f first = laid(along, new Vector3f(0.0F, 1.0F, 0.0F)), second = laid(new Vector3f(side * (0.012F * breath - 0.005F), 0.13F, 1.0F).normalize(),
			new Vector3f(side * 0.10F, -1.0F, 0.1F));
		// the long part hangs on the short one, which is narrowed: its place and its turn are worked out from there
		Vector3f joint = first.transformTranspose(along.mul(INNER_LENGTH).add(side * 0.75F, 3.2F, 1.0F));
		joint.z /= INNER_WIDTH;
		Matrix3f turn = new Matrix3f(first).transpose().mul(second);
		lay(inner, inner.x + side * 0.9F, inner.y + 1.5F, inner.z - 1.0F, first, INNER_WIDTH, shut);
		lay(outer, joint.x, joint.y, joint.z, turn, OUTER_WIDTH / INNER_WIDTH, shut);
	}

	/** The turn that lays a wing (which grows up from its joint) {@code along} a way, its feathers trailing the other. */
	private static Matrix3f laid(Vector3f along, Vector3f trail) {
		Vector3f y = new Vector3f(along).negate(), z = new Vector3f(trail).sub(new Vector3f(y).mul(trail.dot(y))).normalize();
		return new Matrix3f(new Vector3f(y).cross(z), y, z);
	}

	private static void lay(ModelPart part, float x, float y, float z, Matrix3f turn, float width, float shut) {
		Quaternionf to = new Quaternionf().setFromNormalized(turn), from = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
		Vector3f angles = new Matrix3f().set(from.slerp(to, shut)).getEulerAnglesZYX(new Vector3f());
		part.setPos(Mth.lerp(shut, part.x, x), Mth.lerp(shut, part.y, y), Mth.lerp(shut, part.z, z));
		part.setRotation(angles.x, angles.y, angles.z);
		part.zScale *= Mth.lerp(shut, 1.0F, width);
	}
}
