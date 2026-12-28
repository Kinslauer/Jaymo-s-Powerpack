package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.client.starlight.anim.TheGatekeeperAnimation;
import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The Gatekeeper's model: Eternal Starlight's (MIT, LeoMinecraftModding), its geometry and animations copied over by
 * {@code tools/port_starlight_models.py}. Calm, he sits or leans on his wall, and gestures as he talks; fighting, he
 * runs and plays the move the server runs, or his parry between moves. He holds his weapons in his hands.
 */
class TheGatekeeperModel extends EntityModel<GatekeeperState> implements ArmedModel<GatekeeperState> {
	private final ModelPart root, body, head, leftArm, rightArm, leftHand, rightHand, leftLeg, rightLeg;
	private final KeyframeAnimation sit, stand, talk, run, block;
	private final KeyframeAnimation[] moves = new KeyframeAnimation[19];

	TheGatekeeperModel(ModelPart mesh) {
		super(mesh);
		this.root = mesh.getChild("root");
		this.body = this.root.getChild("body");
		this.head = this.body.getChild("head");
		this.leftArm = this.body.getChild("left_arm");
		this.rightArm = this.body.getChild("right_arm");
		this.leftHand = this.leftArm.getChild("left_hand");
		this.rightHand = this.rightArm.getChild("right_hand");
		this.leftLeg = this.root.getChild("left_leg");
		this.rightLeg = this.root.getChild("right_leg");
		this.sit = bake(TheGatekeeperAnimation.SIT);
		this.stand = bake(TheGatekeeperAnimation.STAND);
		this.talk = bake(TheGatekeeperAnimation.TALK);
		this.run = bake(TheGatekeeperAnimation.RUN);
		this.block = bake(TheGatekeeperAnimation.BLOCK);
		this.moves[TheGatekeeper.STEP_BACK] = bake(TheGatekeeperAnimation.STEP_BACK);
		this.moves[TheGatekeeper.JUMP_START] = bake(TheGatekeeperAnimation.JUMP_START);
		this.moves[TheGatekeeper.JUMP_TRANSITION] = bake(TheGatekeeperAnimation.JUMP_TRANSITION);
		this.moves[TheGatekeeper.JUMP_END] = bake(TheGatekeeperAnimation.JUMP_END);
		this.moves[TheGatekeeper.SWORD] = bake(TheGatekeeperAnimation.SWORD);
		this.moves[TheGatekeeper.GREATSWORD] = bake(TheGatekeeperAnimation.GREATSWORD);
		this.moves[TheGatekeeper.HAMMER] = bake(TheGatekeeperAnimation.HAMMER);
		this.moves[TheGatekeeper.DASH] = bake(TheGatekeeperAnimation.DASH);
		this.moves[TheGatekeeper.GREATSWORD_COMBO] = bake(TheGatekeeperAnimation.GREATSWORD_COMBO);
		this.moves[TheGatekeeper.BOW] = bake(TheGatekeeperAnimation.BOW);
		this.moves[TheGatekeeper.BOW_COMBO] = bake(TheGatekeeperAnimation.BOW_COMBO);
		this.moves[TheGatekeeper.CAST_FIREBALL] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.TELEPORT] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.BURST] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.EAT] = bake(TheGatekeeperAnimation.EAT);
		this.moves[TheGatekeeper.EAT_FAIL] = bake(TheGatekeeperAnimation.EAT_FAIL);
	}

	private KeyframeAnimation bake(AnimationDefinition definition) {
		return definition.bake(this.root());
	}

	/** The moves he plays standing still (no run under them). */
	private static boolean planted(int move) {
		return move == TheGatekeeper.STEP_BACK || move == TheGatekeeper.JUMP_END || move == TheGatekeeper.SWORD || move == TheGatekeeper.GREATSWORD
			|| move == TheGatekeeper.HAMMER || move == TheGatekeeper.DASH || move == TheGatekeeper.GREATSWORD_COMBO || move >= TheGatekeeper.SEIZE;
	}

	@Override
	public void setupAnim(GatekeeperState state) {
		super.setupAnim(state);
		this.head.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot = state.xRot * Mth.DEG_TO_RAD;
		TheGatekeeper g = state.entity;
		if (g == null) {
			return;
		}
		if (!g.activated()) {
			this.sit.apply(g.sit, state.ageInTicks);
			this.stand.apply(g.stand, state.ageInTicks);
			this.talk.apply(g.talk, state.ageInTicks);
		} else if (state.deathTime <= 0.0F) {
			int move = g.behaviorState();
			if (!planted(move)) {
				this.run.applyWalk(state.walkAnimationPos, state.walkAnimationSpeed, 2.0F, 1.0F);
			}
			if (move == TheGatekeeper.SEIZE) {
				this.seizes(state.ageInTicks - g.moveAt);
			} else if (move == TheGatekeeper.STALK) {
				this.rides(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move > 0 && move < this.moves.length && this.moves[move] != null) {
				this.moves[move].apply(g.move, state.ageInTicks);
			} else {
				this.block.apply(g.block, state.ageInTicks);
			}
		}
	}

	private static float ease(float from, float to, float t) {
		float f = Mth.clamp((t - from) / (to - from), 0.0F, 1.0F);
		return f * f * (3.0F - 2.0F * f);
	}

	/** Seizing somebody: his hand drawn back, flung out after the tendrils, raised with who they hold, and brought down as he throws them. */
	private void seizes(float t) {
		float back = ease(0.0F, 8.0F, t) - ease(TheGatekeeper.SEIZE_OUT - 1, TheGatekeeper.SEIZE_OUT + 3, t), out = ease(TheGatekeeper.SEIZE_OUT - 1, TheGatekeeper.SEIZE_OUT + 3, t);
		float up = ease(TheGatekeeper.SEIZE_CATCH, TheGatekeeper.SEIZE_CATCH + 12, t), thrown = ease(TheGatekeeper.SEIZE_THROW - 3, TheGatekeeper.SEIZE_THROW + 2, t);
		float left = 1.0F - ease(TheGatekeeper.SEIZE_THROW + 5, TheGatekeeper.SEIZE_THROW + 14, t);
		this.rightArm.xRot += (back * 0.7F - out * 1.5F - (up - thrown) * 1.3F + thrown * 0.6F) * left;
		this.leftArm.xRot += (-back * 0.6F - out * 0.5F - (up - thrown) * 1.6F) * left;
		this.leftArm.zRot -= back * 0.4F * left;
		this.body.yRot += (back * 0.5F - (out - up) * 0.35F) * left;
		this.body.xRot += (out * 0.2F - (up - thrown) * 0.45F + thrown * 0.3F) * left;
		this.leftLeg.xRot -= (0.3F * out + 0.2F * thrown) * left;
		this.rightLeg.xRot += (0.35F * out + 0.15F * thrown) * left;
	}

	/** Carried by his tendrils: he leans into it and his legs hang. */
	private void rides(float t, float age) {
		float in = ease(0.0F, 8.0F, t), sway = Mth.sin(age * 0.18F) * 0.06F;
		this.body.xRot += 0.28F * in + sway * 0.5F;
		this.rightArm.xRot += (-0.55F + sway) * in;
		this.rightArm.zRot += 0.35F * in;
		this.leftArm.xRot += (0.35F - sway) * in;
		this.leftArm.zRot -= 0.5F * in;
		this.leftLeg.xRot += (0.45F + sway) * in;
		this.rightLeg.xRot += (0.15F - sway) * in;
	}

	@Override
	public void translateToHand(GatekeeperState state, HumanoidArm arm, PoseStack poseStack) {
		this.root().translateAndRotate(poseStack);
		this.root.translateAndRotate(poseStack);
		this.body.translateAndRotate(poseStack);
		(arm == HumanoidArm.LEFT ? this.leftArm : this.rightArm).translateAndRotate(poseStack);
		(arm == HumanoidArm.LEFT ? this.leftHand : this.rightHand).translateAndRotate(poseStack);
		poseStack.translate(0.0F, -0.55F, 0.0F);
	}
}
