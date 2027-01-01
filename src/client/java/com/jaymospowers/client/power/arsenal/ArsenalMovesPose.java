package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.power.arsenal.ArsenalCloseMoves;
import com.jaymospowers.power.arsenal.ArsenalFarMoves;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;

/**
 * Third-person body and arm poses for Arsenal's Close and Far stance moves (Rain Storm upside-down spin,
 * Honeycomb crossed pistols, Fireworks 360° spin, Prop Shredder blade spin, Million Stab, Dance Macabre, Real Impact).
 */
public final class ArsenalMovesPose {
	public record State(int farPose, int closePose, float age) {
	}

	public static final RenderStateDataKey<State> KEY = RenderStateDataKey.create(() -> "jaymospowers:arsenal_moves_pose");

	private ArsenalMovesPose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state) {
		if (!(entity instanceof Player player) || state.isSpectator) {
			state.setData(KEY, null);
			return;
		}
		int fp = ArsenalFarMoves.pose(player);
		if (fp == ArsenalFarMoves.HONEYCOMB && com.jaymospowers.armory.TwinGuns.brace(player)) {
			// (a brace is crossed by its own hold, so the pistols stay in the hands: TaczOneHand)
			fp = ArsenalFarMoves.NONE;
		}
		int cp = ArsenalCloseMoves.pose(player);
		if (fp == ArsenalFarMoves.NONE && cp == ArsenalCloseMoves.POSE_NONE) {
			state.setData(KEY, null);
			return;
		}
		state.setData(KEY, new State(fp, cp, state.ageInTicks));
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(model instanceof HumanoidModel<?> body) || !(renderState instanceof AvatarRenderState avatar)) {
			return;
		}
		State st = avatar.getData(KEY);
		if (st == null) {
			return;
		}
		float age = st.age();
		switch (st.farPose()) {
			case ArsenalFarMoves.RAIN_STORM -> {
				// Inverted upside-down spin with both pistols aimed straight down
				body.body.zRot = Mth.PI;
				body.head.zRot = Mth.PI;
				body.leftArm.xRot = -Mth.PI * 0.95F;
				body.rightArm.xRot = -Mth.PI * 0.95F;
				body.leftArm.zRot = -0.25F;
				body.rightArm.zRot = 0.25F;
				body.body.yRot = age * 0.65F;
			}
			case ArsenalFarMoves.HONEYCOMB -> {
				// Pistols crossed in front of the chest, recoiling alternately
				float kick = Mth.sin(age * 1.6F) * 0.14F;
				body.rightArm.xRot = -1.45F + kick;
				body.leftArm.xRot = -1.45F - kick;
				body.rightArm.yRot = -0.45F;
				body.leftArm.yRot = 0.45F;
			}
			case ArsenalFarMoves.FIREWORKS -> {
				// 360-degree spin burst with arms flung wide
				body.body.yRot = age * 0.95F;
				body.rightArm.xRot = -1.4F;
				body.leftArm.xRot = -1.4F;
				body.rightArm.zRot = 0.85F;
				body.leftArm.zRot = -0.85F;
			}
			default -> {
			}
		}
		switch (st.closePose()) {
			case ArsenalCloseMoves.POSE_SPIN -> {
				// Whirling blade in front of the chest
				body.rightArm.xRot = -1.2F + Mth.sin(age * 1.4F) * 0.55F;
				body.rightArm.yRot = Mth.cos(age * 1.4F) * 0.55F;
			}
			case ArsenalCloseMoves.POSE_STAB -> {
				// Rapid forward thrusts
				float thrust = Mth.sin(age * 2.4F) * 0.35F;
				body.rightArm.xRot = -1.55F + thrust;
				body.rightArm.z -= thrust * 3.0F;
			}
			case ArsenalCloseMoves.POSE_DANCE -> {
				// Alternating sweeping cuts
				float sweep = Mth.sin(age * 1.2F);
				body.body.yRot = sweep * 0.45F;
				body.rightArm.xRot = -1.3F + sweep * 0.5F;
				body.rightArm.yRot = sweep * 0.6F;
			}
			case ArsenalCloseMoves.POSE_UPPERCUT -> {
				// Rising uppercut
				body.rightArm.xRot = -2.45F;
				body.leftArm.xRot = 0.55F;
				body.body.xRot = -0.25F;
			}
			default -> {
			}
		}
	}
}
