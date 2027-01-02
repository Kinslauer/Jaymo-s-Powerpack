package com.jaymoskitchen.pw.client;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;

/**
 * Which of our poses is on a body, in Kitchen's port of Powers' PoseTakeover: the combat's stances (the armed hold, the
 * guard, the attention stance) give way to every other pose Kitchen draws (the freerun's, the ledge, a mount climb, a
 * stagger or bash, Kitchen's ragdolls and corpse carries), and a mob's id rides on its render state so the stances can
 * find the mob behind it. A player under one of them has Entity Model Features paused, as in Powers' version (by
 * reflection here: {@link EmfHold}), so Fresh Animations doesn't lay its own arms back over ours.
 */
public final class PoseTakeover {
	/** A mob's entity id on its render state (set for every non-player as it's extracted). */
	public static final RenderStateDataKey<Integer> MOB_ID = RenderStateDataKey.create(() -> "jaymoskitchen:mob_id");

	private PoseTakeover() {
	}

	/** From LivingEntityRenderer.extractRenderState: a mob's id onto its state. */
	public static void markMob(Entity entity, LivingEntityRenderState state) {
		if (!(state instanceof AvatarRenderState)) {
			state.setData(MOB_ID, entity.getId());
		}
	}

	/** One of our poses other than the fighting stances or weapon guard is on a mob: fighting stances yield to it. */
	public static boolean mobPosedOtherwise(LivingEntityRenderState s) {
		return s.getData(MountClimbPose.KEY) != null || NpcClimbPose.active(s)
			|| s.getData(com.jaymoskitchen.pw.client.combat.StaggerPose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.combat.BashPose.KEY) != null
			|| kitchenPosed(s);
	}

	/** One of our poses is on a mob, the fighting stances and guard included. */
	public static boolean mobPosed(LivingEntityRenderState s) {
		return mobPosedOtherwise(s) || com.jaymoskitchen.client.ragdoll.BalanceDraw.on(s) || stanced(s);
	}

	/** A mob is in a fighting stance or a guard. */
	static boolean stanced(LivingEntityRenderState s) {
		return s.getData(com.jaymoskitchen.pw.client.combat.ParryPose.KEY) != null
			|| com.jaymoskitchen.pw.client.combat.ArmedPose.on(s) || com.jaymoskitchen.pw.client.combat.AttentionPose.on(s);
	}

	/** Kitchen's own poses on a body: a corpse carried, lying, dragged, sprawled or pinned, a ragdoll, a player carrying one. */
	private static final RenderStateDataKey<?>[] KITCHEN_POSES = {
		com.jaymoskitchen.client.corpse.Limp.KEY, com.jaymoskitchen.client.corpse.Flop.KEY,
		com.jaymoskitchen.client.corpse.Ragdoll.KEY, com.jaymoskitchen.client.corpse.Pinned.KEY,
		com.jaymoskitchen.client.ragdoll.RagdollPose.KEY, com.jaymoskitchen.client.corpse.DragPose.KEY,
		com.jaymoskitchen.client.corpse.CarryPose.KEY, com.jaymoskitchen.client.corpse.CarryPose.ONE_HAND};

	/** Whether one of Kitchen's poses ({@link #KITCHEN_POSES}) is on {@code s}. The carry keys hold false when not carrying. */
	static boolean kitchenPosed(EntityRenderState s) {
		for (RenderStateDataKey<?> key : KITCHEN_POSES) {
			Object value = s.getData(key);
			if (value != null && !Boolean.FALSE.equals(value)) {
				return true;
			}
		}
		return false;
	}

	/** Drawing a bow, loading or aiming a crossbow, or raising a trident: the game's own arm pose. */
	static boolean aiming(AvatarRenderState s) {
		return aims(s.rightArmPose) || aims(s.leftArmPose);
	}

	private static boolean aims(HumanoidModel.ArmPose pose) {
		return pose == HumanoidModel.ArmPose.BOW_AND_ARROW || pose == HumanoidModel.ArmPose.CROSSBOW_CHARGE
			|| pose == HumanoidModel.ArmPose.CROSSBOW_HOLD || pose == HumanoidModel.ArmPose.THROW_TRIDENT;
	}

	/**
	 * One of our poses or clips is on a player, the fighting stances and guard included: a weapon's guard (ParryPose), the
	 * armed stance (ArmedPose), standing to attention, a stance, guard, swing, parry or roll clip playing on the body
	 * (FieryCombatClient#SHOWN), or any pose the stances give way to ({@link #posedOtherwise}).
	 */
	public static boolean posed(AvatarRenderState s) {
		return posedOtherwise(s) || com.jaymoskitchen.client.ragdoll.BalanceDraw.on(s) || s.getData(com.jaymoskitchen.pw.client.combat.ParryPose.KEY) != null
			|| com.jaymoskitchen.pw.client.combat.ArmedPose.on(s) || com.jaymoskitchen.pw.client.combat.AttentionPose.on(s)
			|| Boolean.TRUE.equals(s.getData(com.jaymoskitchen.pw.client.combat.FieryCombatClient.SHOWN));
	}

	/** From LivingEntityRenderer.submit, before the player is animated and drawn: Entity Model Features paused while {@link #posed}. */
	public static void beginDraw(LivingEntityRenderState state) {
		if (state instanceof AvatarRenderState avatar) {
			EmfHold.hold(avatar.id, posed(avatar));
		}
	}

	/** One of our poses other than the fighting stances is on a player: the stances give way to it. */
	public static boolean posedOtherwise(AvatarRenderState s) {
		return aiming(s) || kitchenPosed(s) || s.getData(LedgePose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.freerun.RunPose.SLIDE) != null
			|| s.getData(com.jaymoskitchen.pw.client.freerun.BalancePose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.freerun.UpRunPose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.freerun.BarHangPose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.freerun.moves.RunMovesPose.KEY) != null
			|| com.jaymoskitchen.pw.client.stamina.EvadePose.takesOver(s)
			|| s.getData(com.jaymoskitchen.pw.client.combat.StaggerPose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.combat.BashPose.KEY) != null
			|| s.getData(com.jaymoskitchen.pw.client.finisher.FinisherPose.KEY) != null
			|| s.getData(MountClimbPose.KEY) != null;
	}
}
