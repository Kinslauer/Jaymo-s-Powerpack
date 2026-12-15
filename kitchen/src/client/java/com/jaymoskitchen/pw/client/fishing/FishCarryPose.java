package com.jaymoskitchen.pw.client.fishing;

import com.jaymoskitchen.KMth;

import com.jaymoskitchen.pw.core.Carry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Kitchen's copy of Powers' CarryPose, for the one thing Kitchen's players carry: a live fish ({@link Carry}). The fish
 * stands at its holder's feet on the server and is drawn here hanging by its tail from the right hand, thrashing in
 * bursts as a landed fish does; the holder's right arm is held out ahead at hip height.
 * <p>
 * (Andy, 2026-12-13) A small animal hung by the tail ({@link com.jaymoskitchen.pw.core.TailHold}) hangs from the same
 * hand upside down, belly to the holder, struggling (harder as it's killed) and jerking when shaken.
 */
public final class FishCarryPose {
	static final RenderStateDataKey<Held> HELD_KEY = RenderStateDataKey.create(() -> "jaymoskitchen:carry_fish");
	static final RenderStateDataKey<Boolean> HOLDING_KEY = RenderStateDataKey.create(() -> "jaymoskitchen:carrying_fish");
	/** Where the hand holds it, off the holder's feet (blocks: right, up, ahead), and how far in from the tail's end. */
	static final float FISH_HAND_RIGHT = 0.36F, FISH_HAND_UP = 1.02F, FISH_HAND_AHEAD = 0.5F, FISH_GRIP = 0.06F;
	/** The thrash (degrees at most) and the share of it left between bursts. */
	static final float FISH_FLOP = 28.0F, FISH_TWIST = 14.0F, FISH_KICK = 18.0F, FISH_REST = 0.2F;
	/** The holder's right arm, out ahead and a little out (radians). */
	static final float PART_ARM = -0.95F, PART_ARM_OUT = 0.1F;

	/** An animal hung by the tail: past its rump the grip is this far (blocks); its struggle still, and as it's killed, and a shake's jerk (degrees). */
	static final float TAIL_REACH = 0.15F, TAIL_SWING = 10.0F, TAIL_STRUGGLE = 25.0F, TAIL_SHAKE = 32.0F;

	/**
	 * A fish (or an animal) in the hand: its holder's body turn, its clock, and its size; for an animal, {@code animal},
	 * how far through a shake and a held kill it is (0 to 1).
	 */
	record Held(float bodyRot, float time, float width, float height, boolean animal, float shake, float wring) {
	}

	private FishCarryPose() {
	}

	/** From LivingEntityRenderer.extractRenderState (last). */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		state.setData(HOLDING_KEY, entity.hasAttached(Carry.CARRYING) ? Boolean.TRUE : null);
		LivingEntity holder = Carry.holderOf(entity);
		if (holder == null) {
			state.setData(HELD_KEY, null);
			return;
		}
		float bodyRot = Mth.rotLerp(partialTicks, holder.yBodyRotO, holder.yBodyRot);
		boolean animal = !com.jaymoskitchen.pw.fishing.LiveFish.isFish(entity);
		float shake = 0.0F, wring = 0.0F;
		if (animal) {
			float now = entity.level().getGameTime() + partialTicks;
			Long shaken = entity.getAttached(com.jaymoskitchen.pw.core.TailHold.SHAKEN);
			float since = shaken == null ? Float.MAX_VALUE : now - shaken;
			shake = since >= 0.0F && since < com.jaymoskitchen.pw.core.TailHold.SHAKE_TICKS ? since / com.jaymoskitchen.pw.core.TailHold.SHAKE_TICKS : 0.0F;
			Long until = entity.getAttached(com.jaymoskitchen.pw.core.TailHold.WRING);
			wring = until == null ? 0.0F : KMth.clamp(1.0F - (until - now) / com.jaymoskitchen.pw.core.TailHold.KILL_TICKS, 0.0F, 1.0F);
		}
		state.setData(HELD_KEY, new Held(bodyRot, entity.tickCount + partialTicks, entity.getBbWidth(), entity.getBbHeight(), animal, shake, wring));
		// turned to the holder's facing, and held by the tail, not flopped on its side as on the ground
		state.bodyRot = bodyRot;
		state.yRot = 0.0F;
		state.xRot = 0.0F;
		state.walkAnimationSpeed = 0.0F;
		if (!animal) {
			state.isInWater = true;
		}
		state.shadowRadius = 0.0F;
	}

	/** From LivingEntityRenderer.setupRotations (last): the fish moved from the holder's feet up into the hand. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		Held held = state.getData(HELD_KEY);
		if (held == null) {
			return;
		}
		float scale = Math.max(entityScale, 0.01F);
		poseStack.scale(1.0F / scale, 1.0F / scale, 1.0F / scale);
		float t = held.time();
		if (held.animal()) {
			tail(poseStack, held);
			poseStack.scale(scale, scale, scale);
			return;
		}
		// bursts of thrashing with stiller spells between
		float burst = Math.max(FISH_REST, Mth.sin(t * 0.11F) * 0.5F + Mth.sin(t * 0.047F + 1.3F) * 0.5F);
		poseStack.translate(FISH_HAND_RIGHT, FISH_HAND_UP, -FISH_HAND_AHEAD);
		poseStack.rotateDegrees(Axis.ZP, Mth.sin(t * 1.3F) * FISH_FLOP * burst);
		poseStack.rotateDegrees(Axis.XP, Mth.cos(t * 0.9F) * FISH_TWIST * burst);
		// tail up (its +Z), side on to the holder
		poseStack.rotateDegrees(Axis.ZP, 90.0F);
		poseStack.rotateDegrees(Axis.YP, 90.0F);
		poseStack.rotateDegrees(Axis.YP, Mth.sin(t * 2.1F) * FISH_KICK * burst);
		poseStack.translate(0.0F, -held.height() * 0.5F, -(held.width() * 0.5F - FISH_GRIP));
		poseStack.scale(scale, scale, scale);
	}

	/**
	 * An animal from its holder's feet to hanging upside down by the tail from the right hand: the hand, the swing from the
	 * grip (its struggle, a shake's jerks), then turned tail up with its belly to the holder, lowered so the grip is just past
	 * its rump.
	 */
	private static void tail(PoseStack poseStack, Held held) {
		float t = held.time();
		float struggle = TAIL_SWING + TAIL_STRUGGLE * held.wring();
		float jerk = held.shake() > 0.0F ? Mth.sin(held.shake() * Mth.PI * 3.0F) * (1.0F - held.shake()) * TAIL_SHAKE : 0.0F;
		poseStack.translate(FISH_HAND_RIGHT, FISH_HAND_UP, -FISH_HAND_AHEAD);
		poseStack.rotateDegrees(Axis.ZP, Mth.sin(t * (0.6F + held.wring() * 1.2F)) * struggle + jerk);
		poseStack.rotateDegrees(Axis.XP, Mth.cos(t * 0.45F) * struggle * 0.5F + jerk * 0.4F);
		poseStack.rotateDegrees(Axis.YP, Mth.sin(t * 0.23F) * struggle * 1.5F);
		// tail (its +Z) up, belly to the holder
		poseStack.rotateDegrees(Axis.XP, -90.0F);
		poseStack.translate(0.0F, -held.height() * 0.6F, -(held.width() * 0.5F + TAIL_REACH));
	}

	/** From HumanoidModel.setupAnim (last): the holder's right arm out, holding it up. */
	public static void arms(HumanoidModel<?> model, @Nullable HumanoidRenderState state) {
		if (state == null || state.getData(HOLDING_KEY) == null) {
			return;
		}
		model.rightArm.xRot = PART_ARM;
		model.rightArm.yRot = 0.0F;
		model.rightArm.zRot = PART_ARM_OUT;
	}
}
