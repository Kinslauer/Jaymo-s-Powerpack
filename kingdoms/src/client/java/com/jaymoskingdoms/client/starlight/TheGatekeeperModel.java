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
final class TheGatekeeperModel extends EntityModel<GatekeeperState> implements ArmedModel<GatekeeperState> {
	private final ModelPart root, body, head, leftArm, rightArm, leftHand, rightHand;
	private final KeyframeAnimation sit, stand, talk, run, block;
	private final KeyframeAnimation[] moves = new KeyframeAnimation[16];

	TheGatekeeperModel(ModelPart mesh) {
		super(mesh);
		this.root = mesh.getChild("root");
		this.body = this.root.getChild("body");
		this.head = this.body.getChild("head");
		this.leftArm = this.body.getChild("left_arm");
		this.rightArm = this.body.getChild("right_arm");
		this.leftHand = this.leftArm.getChild("left_hand");
		this.rightHand = this.rightArm.getChild("right_hand");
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
		this.moves[TheGatekeeper.EAT] = bake(TheGatekeeperAnimation.EAT);
		this.moves[TheGatekeeper.EAT_FAIL] = bake(TheGatekeeperAnimation.EAT_FAIL);
	}

	private KeyframeAnimation bake(AnimationDefinition definition) {
		return definition.bake(this.root());
	}

	/** The moves he plays standing still (no run under them). */
	private static boolean planted(int move) {
		return move == TheGatekeeper.STEP_BACK || move == TheGatekeeper.JUMP_END || move == TheGatekeeper.SWORD || move == TheGatekeeper.GREATSWORD
			|| move == TheGatekeeper.HAMMER || move == TheGatekeeper.DASH || move == TheGatekeeper.GREATSWORD_COMBO;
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
			if (move > 0 && move < this.moves.length && this.moves[move] != null) {
				this.moves[move].apply(g.move, state.ageInTicks);
			} else {
				this.block.apply(g.block, state.ageInTicks);
			}
		}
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
