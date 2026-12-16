package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Chats;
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
 * Talking bodies ({@link Chats#emote}): for an emote's {@link Chats.Emote#ticks} the arms and head of whoever talks act out
 * the words, eased in and out, laid over the model right after it's posed as {@link CastPose} is. Andy, 2026-12-03: "they
 * should emote, (rubbing head, gesturing while speaking casually, pointing, clap, laugh, etc." Arm turns as
 * {@link CastPose}'s: x forward and up from hanging, y in across the chest (negative for the right arm), z out to the side.
 */
public final class TalkPose {
	/** Easing in and out (ticks). */
	static final float IN = 5.0F, OUT = 7.0F;
	/** Straight ahead. */
	static final float AHEAD = -Mth.HALF_PI;

	/** This frame's {emote, weight, ticks into it} on a talker's render state. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:talk_pose");

	/** Entity id → {emote, the entity's age when it began}. */
	private static final Int2ObjectMap<float[]> TALKING = new Int2ObjectOpenHashMap<>();

	private TalkPose() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Chats.Act.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(payload.entity());
			if (entity != null && payload.emote() >= 0 && payload.emote() < Chats.Emote.values().length) {
				TALKING.put(payload.entity(), new float[] {payload.emote(), entity.tickCount});
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TALKING.clear());
	}

	/**
	 * (Andy's pick d3) {@code entity} acts out {@code emote} here, as if the server had said so: the talk box's speaker nods,
	 * lifts the head on a question, looks down on a "...", breathes while waiting. Not over one already playing unless {@code over}.
	 */
	public static void play(Entity entity, Chats.Emote emote, boolean over) {
		if (over || !TALKING.containsKey(entity.getId())) {
			TALKING.put(entity.getId(), new float[] {emote.ordinal(), entity.tickCount});
		}
	}

	/** Whether {@code entity} is acting something out just now. */
	public static boolean busy(Entity entity) {
		float[] talk = TALKING.get(entity.getId());
		return talk != null && entity.tickCount - talk[1] < Chats.Emote.values()[(int) talk[0]].ticks;
	}

	private static float @org.jspecify.annotations.Nullable [] now(Entity entity, float partialTicks) {
		float[] talk = TALKING.get(entity.getId());
		if (talk == null) {
			return null;
		}
		int ticks = Chats.Emote.values()[(int) talk[0]].ticks;
		float age = entity.tickCount + partialTicks - talk[1];
		if (age < 0.0F || age >= ticks) {
			TALKING.remove(entity.getId());
			return null;
		}
		float w = Math.min(ease(age / IN), ease((ticks - age) / OUT));
		return new float[] {talk[0], w, age};
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Render-state extraction: a talker's emote for this frame. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (TALKING.isEmpty()) {
			return;
		}
		float[] pose = now(entity, partialTicks);
		if (pose != null) {
			state.setData(KEY, pose);
		}
	}

	/** Right after a model was posed for this state: the words acted out. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		float[] pose = living.getData(KEY);
		if (pose == null) {
			return;
		}
		boolean left = state instanceof HumanoidRenderState h && h.mainArm == HumanoidArm.LEFT;
		ModelPart lead = left ? m.leftArm : m.rightArm, other = left ? m.rightArm : m.leftArm;
		float side = left ? -1.0F : 1.0F, w = pose[1], age = pose[2];
		switch (Chats.Emote.values()[(int) pose[0]]) {
			case GESTURE -> {
				// the forearms up, the hands turning over the words, one then the other
				float a = age * 0.35F;
				set(lead, -0.75F + Mth.sin(a) * 0.25F, -0.25F * side + Mth.cos(a) * 0.15F, 0.05F * side, w);
				set(other, -0.55F + Mth.sin(a + 2.1F) * 0.2F, 0.25F * side + Mth.cos(a + 2.1F) * 0.12F, -0.05F * side, w);
				m.head.xRot += Mth.sin(a * 0.5F) * 0.08F * w;
			}
			case POINT -> {
				// the arm thrust out along the eye, held, the other at the side
				set(lead, AHEAD + m.head.xRot * 0.8F, m.head.yRot * 0.8F, 0.0F, w);
				set(other, -0.1F, 0.0F, -0.15F * side, w);
			}
			case CLAP -> {
				// both arms out in front, the hands meeting and parting
				float open = (Mth.sin(age * 1.1F) + 1.0F) * 0.5F;
				set(lead, -1.25F, Mth.lerp(open, -0.55F, -0.15F) * side, 0.0F, w);
				set(other, -1.25F, Mth.lerp(open, 0.55F, 0.15F) * side, 0.0F, w);
			}
			case LAUGH -> {
				// head thrown back, shoulders shaking, a hand at the belly
				float shake = Mth.sin(age * 1.6F) * 0.12F;
				m.head.xRot += (-0.45F + shake) * w;
				set(lead, -0.45F + shake, -0.55F * side, 0.0F, w);
				set(other, shake, 0.0F, (-0.25F - shake) * side, w);
			}
			case RUB_HEAD -> {
				// a hand up behind the head, rubbing; the head dipped
				float rub = Mth.sin(age * 0.7F) * 0.18F;
				set(lead, -2.75F, -0.55F * side, (0.35F + rub) * side, w);
				m.head.xRot += 0.22F * w;
				m.head.zRot += -0.1F * side * w;
			}
			case PLEAD -> {
				// both hands out low, palms up, lifted with the asking
				float lift = Mth.sin(age * 0.25F) * 0.12F;
				set(lead, -1.05F - lift, -0.2F * side, 0.0F, w);
				set(other, -1.05F - lift, 0.2F * side, 0.0F, w);
				m.head.xRot -= 0.12F * w;
			}
			case SHAKE -> {
				// the head shaken, a hand waved off low across the body
				m.head.yRot += Mth.sin(age * 0.9F) * 0.45F * w;
				set(lead, -0.6F, Mth.lerp((Mth.sin(age * 0.6F) + 1.0F) * 0.5F, -0.6F, 0.2F) * side, 0.0F, w);
			}
			case CRY -> {
				// face in the hands, head down, shoulders heaving
				float heave = Mth.sin(age * 0.45F) * 0.07F;
				set(lead, -2.2F + heave, -0.55F * side, 0.0F, w);
				set(other, -2.2F + heave, 0.55F * side, 0.0F, w);
				m.head.xRot += (0.45F + heave) * w;
			}
			case NOD -> m.head.xRot += Math.max(0.0F, Mth.sin(age * 0.6F)) * 0.35F * w;
			// ---- pondering (Pondering): the head's turn and lift come from the server's look; these are the body's part
			case LOOK_AROUND -> {
				// the gif: the body still, the head tipped a little now one way, now the other, hands loose
				m.head.zRot += Mth.sin(age * 0.07F) * 0.12F * w;
				set(lead, 0.05F, 0.0F, 0.06F * side, w);
				set(other, 0.05F, 0.0F, -0.06F * side, w);
			}
			case KICK -> {
				// the foot drawn back, swung at the dirt, a smaller scuff after; hands at the sides
				float t = age / Chats.Emote.KICK.ticks;
				float swing = t < 0.2F ? 0.0F : t < 0.38F ? (t - 0.2F) / 0.18F * 0.45F : t < 0.48F ? 0.45F - (t - 0.38F) / 0.1F * 1.15F
					: t < 0.65F ? -0.7F + (t - 0.48F) / 0.17F * 0.7F : t < 0.8F ? Mth.sin((t - 0.65F) / 0.15F * Mth.PI) * -0.3F : 0.0F;
				ModelPart foot = left ? m.leftLeg : m.rightLeg;
				foot.xRot = Mth.lerp(w, foot.xRot, swing);
				set(lead, -0.1F, 0.0F, 0.2F * side, w);
				set(other, -0.1F, 0.0F, -0.2F * side, w);
			}
			case HIPS -> {
				// hands on hips: elbows out, the weight on one leg
				set(lead, 0.35F, 0.0F, 0.65F * side, w);
				set(other, 0.35F, 0.0F, -0.65F * side, w);
				ModelPart rest = left ? m.rightLeg : m.leftLeg;
				rest.zRot = Mth.lerp(w, rest.zRot, -0.1F * side);
				m.head.zRot += 0.06F * side * w;
			}
			case CHIN -> {
				// a hand to the chin, the other arm across holding the elbow, the head tipped
				set(lead, -2.05F, -0.62F * side, 0.0F, w);
				set(other, -0.95F, 0.7F * side, 0.0F, w);
				m.head.zRot += 0.16F * side * w;
			}
			case FOLD -> {
				// arms folded, a foot tapping
				set(lead, -0.9F, -0.75F * side, 0.0F, w);
				set(other, -0.8F, 0.75F * side, 0.0F, w);
				ModelPart tap = left ? m.leftLeg : m.rightLeg;
				tap.xRot = Mth.lerp(w, tap.xRot, -Math.max(0.0F, Mth.sin(age * 0.9F)) * 0.16F);
			}
			case POCKETS -> {
				// patting the belt and pockets, one side then the other, the head down at them
				float pat = Mth.sin(age * 1.2F) * 0.12F;
				set(lead, 0.15F + pat, -0.1F * side, 0.28F * side, w);
				set(other, 0.15F - pat, 0.1F * side, -0.28F * side, w);
				m.head.yRot += Mth.sin(age * 0.12F) * 0.35F * w;
			}
			case SKY -> {
				// a hand up shading the eyes
				set(lead, -2.65F, -0.45F * side, 0.0F, w);
				set(other, 0.0F, 0.0F, -0.08F * side, w);
			}
			case STRETCH -> {
				// both arms up and out, the head back in a yawn; then the shoulders rolled
				float t = age / Chats.Emote.STRETCH.ticks;
				if (t < 0.6F) {
					float reach = Mth.sin(Math.min(1.0F, t / 0.25F) * Mth.HALF_PI);
					set(lead, -2.95F * reach, 0.0F, 0.4F * side * reach, w);
					set(other, -2.95F * reach, 0.0F, -0.4F * side * reach, w);
					m.head.xRot += -0.4F * reach * w;
				} else {
					float roll = (age - Chats.Emote.STRETCH.ticks * 0.6F) * 0.5F;
					set(lead, -0.15F + Mth.sin(roll) * 0.25F, 0.0F, (0.12F + Mth.cos(roll) * 0.1F) * side, w);
					set(other, -0.15F + Mth.sin(roll + 1.4F) * 0.25F, 0.0F, (-0.12F - Mth.cos(roll + 1.4F) * 0.1F) * side, w);
				}
			}
			case HUM -> {
				// humming to themselves: the head swaying with it, a hand keeping time
				m.head.zRot += Mth.sin(age * 0.25F) * 0.14F * w;
				m.head.xRot += Mth.sin(age * 0.5F) * 0.05F * w;
				set(lead, -0.3F + Mth.sin(age * 0.5F) * 0.12F, -0.15F * side, 0.05F * side, w);
			}
			case GASP -> {
				// a hand flown up over the mouth, the other half raised, the head drawn back
				float start = Math.min(1.0F, age / 6.0F);
				set(lead, -2.35F * start, -0.6F * side * start, 0.0F, w);
				set(other, -0.7F * start, 0.25F * side * start, 0.0F, w);
				m.head.xRot += -0.2F * start * w;
			}
			case EMBRACE -> {
				// both arms round the one in front, held, swaying a little; the head bowed
				float sway = Mth.sin(age * 0.12F) * 0.06F;
				set(lead, -1.35F + sway, 0.5F * side, 0.0F, w);
				set(other, -1.35F - sway, -0.5F * side, 0.0F, w);
				m.head.xRot += 0.3F * w;
			}
			// ---- the talk box's heads (Andy's pick d3)
			case LIFT -> m.head.xRot -= 0.3F * w;
			case LOOK_DOWN -> m.head.xRot += 0.45F * w;
			case BREATHE -> {
				float rise = (Mth.sin(age * 0.105F) + 1.0F) * 0.5F;
				m.head.xRot -= rise * 0.05F * w;
				set(lead, -rise * 0.04F, 0.0F, (0.04F + rise * 0.03F) * side, w);
				set(other, -rise * 0.04F, 0.0F, -(0.04F + rise * 0.03F) * side, w);
			}
		}
	}

	private static void set(ModelPart part, float x, float y, float z, float w) {
		part.xRot = Mth.lerp(w, part.xRot, x);
		part.yRot = Mth.lerp(w, part.yRot, y);
		part.zRot = Mth.lerp(w, part.zRot, z);
	}
}
