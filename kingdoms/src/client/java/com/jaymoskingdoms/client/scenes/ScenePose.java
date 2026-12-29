package com.jaymoskingdoms.client.scenes;

import com.jaymoskingdoms.SceneActs;
import com.jaymoskingdoms.SceneActs.Act;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

/**
 * The whole-body acts of a cutscene ({@link SceneActs}) drawn on a body, a player's or anyone's: down on a knee, fallen, a
 * blow struck. Laid over the model right after it's posed, as {@code KneePose} is, eased in and out; the talking gestures
 * ({@code TalkPose}) go on top, so one can plead on their knees. Arm turns as there: x forward and up from hanging, y in
 * across the chest (negative for the right arm), z out to the side.
 */
public final class ScenePose {
	/** Easing in and out of an act (ticks); a fall and a blow have their own time. */
	static final float IN = 6.0F, OUT = 7.0F;
	/** How far a body comes down to kneel, on both knees, and to sit (blocks, at scale 1); its hips' height standing. */
	static final float KNEE_DROP = 0.4F, KNEES_DROP = 0.38F, SIT_DROP = 0.62F, HIP = 0.75F;
	/** How long falling takes, and the lift that keeps one lying out of the ground (blocks). */
	static final float FALL_TICKS = 13.0F, LYING = 0.13F;

	/** This frame's {act, weight, ticks into it} on a render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:scene_pose");

	/** What someone's at: since when (their age in ticks), for how long (0: till told), and when they were told to stop (-1: not). */
	private static final class Now {
		final Act act;
		final float since;
		final int ticks;
		float stopped = -1.0F;

		Now(Act act, float since, int ticks) {
			this.act = act;
			this.since = since;
			this.ticks = ticks;
		}
	}

	private static final Int2ObjectMap<Now> DOING = new Int2ObjectOpenHashMap<>();

	private ScenePose() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SceneActs.Doing.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(payload.entity());
			if (entity == null) {
				return;
			}
			if (payload.act() < 0 || payload.act() >= Act.values().length) {
				Now now = DOING.get(payload.entity());
				if (now != null && now.stopped < 0.0F) {
					now.stopped = entity.tickCount;
				}
			} else {
				DOING.put(payload.entity(), new Now(Act.values()[payload.act()], entity.tickCount, payload.ticks()));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DOING.clear());
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Render-state extraction: what they're at this frame. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (DOING.isEmpty()) {
			return;
		}
		Now now = DOING.get(entity.getId());
		if (now == null) {
			return;
		}
		float age = entity.tickCount + partialTicks - now.since;
		float w = now.act == Act.FALL || now.act == Act.STRIKE ? 1.0F : ease(age / IN);
		if (now.ticks > 0) {
			w = Math.min(w, ease((now.ticks - age) / OUT));
		}
		if (now.stopped >= 0.0F) {
			w = Math.min(w, ease(1.0F - (entity.tickCount + partialTicks - now.stopped) / OUT));
		}
		if (age < -1.0F || age > 1.0F && w <= 0.0F) {
			DOING.remove(entity.getId());
			return;
		}
		if (!entity.isPassenger()) {
			state.setData(KEY, new float[] {now.act.ordinal(), w, Math.max(0.0F, age)});
		}
	}

	/** (after {@code setupRotations}) The body as a whole: brought down, bent, thrown back, laid out. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack, float entityScale) {
		float[] pose = state.getData(KEY);
		if (pose == null || state.deathTime > 0.0F) {
			return;
		}
		float w = pose[1], age = pose[2];
		switch (Act.values()[(int)pose[0]]) {
			case KNEEL -> down(poseStack, KNEE_DROP * w, -6.0F * w);
			case BREAK_DOWN -> down(poseStack, KNEES_DROP * w, (-22.0F + Mth.sin(age * 0.4F) * 2.0F) * w);
			case SIT -> down(poseStack, SIT_DROP * w, -4.0F * w);
			case FALL -> {
				// the knees go, then over backward onto the ground
				float t = Mth.clamp(age / FALL_TICKS, 0.0F, 1.0F), over = t * t * w;
				poseStack.translate(0.0F, LYING * over, 0.0F);
				poseStack.rotate(Axis.XP.rotationDegrees(88.0F * over));
			}
			case STRIKE -> {
				// weight back with the blow drawn, thrown forward with it
				float blow = blow(age);
				down(poseStack, 0.0F, blow < 0.0F ? -blow * 8.0F : -blow * 14.0F);
			}
			case STAGGER -> {
				float back = Mth.sin(Mth.clamp(age / Act.STAGGER.ticks, 0.0F, 1.0F) * Mth.PI);
				down(poseStack, 0.05F * back, 20.0F * back);
			}
			case PUSH -> down(poseStack, 0.0F, -12.0F * shove(age) * w);
			case BOW -> down(poseStack, 0.0F, -32.0F * w);
			case HANG_HEAD -> down(poseStack, 0.0F, -6.0F * w);
			default -> {
			}
		}
	}

	/** Lowered by {@code drop}, and bent at the hips by {@code lean} degrees (negative: the top of the body forward). */
	private static void down(PoseStack poseStack, float drop, float lean) {
		poseStack.translate(0.0F, -drop, 0.0F);
		if (lean != 0.0F) {
			float hips = HIP - drop + 0.125F;
			poseStack.translate(0.0F, hips, 0.0F);
			poseStack.rotate(Axis.XP.rotationDegrees(lean));
			poseStack.translate(0.0F, -hips, 0.0F);
		}
	}

	/** Where a blow is: down to -1 as it's drawn back, up to 1 as it lands, and back to 0. */
	private static float blow(float age) {
		float draw = SceneActs.BLOW - 4.0F;
		if (age < draw) {
			return -ease(age / draw);
		}
		if (age < SceneActs.BLOW) {
			return -1.0F + 2.0F * (age - draw) / 4.0F;
		}
		return 1.0F - ease((age - SceneActs.BLOW - 2.0F) / (Act.STRIKE.ticks - SceneActs.BLOW - 2.0F));
	}

	private static float shove(float age) {
		return age < SceneActs.SHOVE ? (age / SceneActs.SHOVE) * (age / SceneActs.SHOVE) : 1.0F - ease((age - SceneActs.SHOVE - 3.0F) / 7.0F);
	}

	/** Right after a model was posed for this state: the limbs. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m) || living.deathTime > 0.0F) {
			return;
		}
		float[] pose = living.getData(KEY);
		if (pose == null) {
			return;
		}
		boolean left = state instanceof HumanoidRenderState h && h.mainArm == HumanoidArm.LEFT;
		ModelPart lead = left ? m.leftArm : m.rightArm, other = left ? m.rightArm : m.leftArm;
		ModelPart leadLeg = left ? m.leftLeg : m.rightLeg, otherLeg = left ? m.rightLeg : m.leftLeg;
		float side = left ? -1.0F : 1.0F, w = pose[1], age = pose[2];
		switch (Act.values()[(int)pose[0]]) {
			case KNEEL -> {
				// one foot planted ahead, the other knee on the ground, a hand on the raised knee
				set(leadLeg, -1.15F, 0.0F, 0.08F * side, w);
				set(otherLeg, 0.12F, 0.0F, -0.06F * side, w);
				set(lead, -0.85F, -0.15F * side, 0.05F * side, w);
				set(other, -0.1F, 0.0F, -0.12F * side, w);
			}
			case BREAK_DOWN -> {
				float heave = Mth.sin(age * 0.45F) * 0.06F;
				set(leadLeg, 0.08F, 0.0F, 0.04F * side, w);
				set(otherLeg, 0.08F, 0.0F, -0.04F * side, w);
				set(lead, -2.0F + heave, -0.5F * side, 0.0F, w);
				set(other, -2.0F + heave, 0.5F * side, 0.0F, w);
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.55F + heave);
			}
			case SIT -> {
				set(leadLeg, -1.45F, 0.16F * side, 0.0F, w);
				set(otherLeg, -1.45F, -0.16F * side, 0.0F, w);
				set(lead, -0.55F, -0.2F * side, 0.0F, w);
				set(other, -0.55F, 0.2F * side, 0.0F, w);
			}
			case FALL -> {
				// arms thrown out as they go, then loose on the ground
				float t = Mth.clamp(age / FALL_TICKS, 0.0F, 1.0F) * w, flung = Mth.sin(t * Mth.PI);
				set(lead, -0.7F * flung, 0.0F, (0.35F + 0.6F * flung) * side, w);
				set(other, -0.5F * flung, 0.0F, -(0.55F + 0.5F * flung) * side, w);
				set(leadLeg, -0.35F * flung, 0.0F, 0.12F * side, w);
				set(otherLeg, -0.1F * flung, 0.0F, -0.08F * side, w);
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.1F);
				m.head.yRot = Mth.lerp(t, m.head.yRot, 0.5F * side);
			}
			case STRIKE -> {
				// the arm up behind the shoulder, then down and across
				float blow = blow(age), up = Math.max(0.0F, -blow), through = Math.max(0.0F, blow);
				float k = Math.max(up, through);
				set(lead, up > 0.0F ? -2.7F : -0.75F, (up > 0.0F ? 0.25F : -0.55F) * side, (up > 0.0F ? 0.3F : 0.0F) * side, k);
				set(other, up > 0.0F ? -0.9F : 0.4F, 0.3F * side, -0.1F * side, k);
				set(leadLeg, 0.35F * up - 0.1F * through, 0.0F, 0.0F, k);
				set(otherLeg, -0.35F * up - 0.45F * through, 0.0F, 0.0F, k);
			}
			case RAISE -> {
				set(lead, -2.9F, -0.1F * side, 0.12F * side, w);
				set(other, -0.3F, 0.0F, -0.2F * side, w);
			}
			case GUARD -> {
				set(lead, -1.75F, -0.65F * side, 0.0F, w);
				set(other, -1.6F, 0.7F * side, 0.0F, w);
				set(leadLeg, 0.3F, 0.0F, 0.05F * side, w);
				set(otherLeg, -0.3F, 0.0F, -0.05F * side, w);
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.2F);
			}
			case STAGGER -> {
				float back = Mth.sin(Mth.clamp(age / Act.STAGGER.ticks, 0.0F, 1.0F) * Mth.PI);
				set(lead, -0.9F, 0.0F, 0.55F * side, back);
				set(other, -0.7F, 0.0F, -0.7F * side, back);
				set(leadLeg, 0.5F, 0.0F, 0.0F, back);
				set(otherLeg, -0.25F, 0.0F, 0.0F, back);
				m.head.xRot = Mth.lerp(back, m.head.xRot, -0.4F);
			}
			case PUSH -> {
				float k = shove(age);
				set(lead, Mth.lerp(k, -0.9F, -1.5F), -0.12F * side, 0.0F, w);
				set(other, Mth.lerp(k, -0.9F, -1.5F), 0.12F * side, 0.0F, w);
				set(leadLeg, 0.4F * k, 0.0F, 0.0F, w);
				set(otherLeg, -0.45F * k, 0.0F, 0.0F, w);
			}
			case HOLD_OUT -> set(lead, -1.35F, -0.15F * side, 0.0F, w);
			case BOW -> {
				set(lead, -0.95F, -0.65F * side, 0.0F, w);
				set(other, 0.4F, 0.0F, -0.12F * side, w);
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.35F);
			}
			case HAND_ON_SHOULDER -> set(lead, -1.6F, -0.3F * side, 0.0F, w);
			case BECKON -> {
				float wave = Mth.sin(age * 0.55F) * 0.35F;
				set(lead, -2.2F + wave, -0.1F * side, 0.25F * side, w);
			}
			case HANG_HEAD -> {
				m.head.xRot = Mth.lerp(w, m.head.xRot, 0.6F);
				set(lead, 0.05F, 0.0F, 0.04F * side, w);
				set(other, 0.05F, 0.0F, -0.04F * side, w);
			}
		}
	}

	private static void set(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}
}
