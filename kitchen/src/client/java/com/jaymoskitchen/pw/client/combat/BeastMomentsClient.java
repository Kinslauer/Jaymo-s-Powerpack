package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.client.MotionSettings;
import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.combat.BeastMoments;
import com.jaymoskitchen.pw.combat.FieryCombat;
import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * How beasts show their end of the Fiery Combat port ({@link BeastMoments}): Andy chose "Code poses on every beast", so
 * nothing here is a new model or a hand-made clip. Fiery Combat (fieryabyss) animates people only; these are ours.
 * <ul>
 * <li><b>The wind-up</b>: through its tell a small beast crouches low and draws back, a big one rears, a bug lifts its
 * front, a flier pulls up, a slime squashes; in the last ticks it snaps forward into the blow. A red tell goes deeper.</li>
 * <li><b>The hard-hit flinch</b>: a big blow rocks the whole body back (the parts' own flinch is
 * {@code HitReactionsClient}'s).</li>
 * <li><b>Parried</b> ({@code recoil}): the head thrown back, a step back. <b>Stunned</b>: head low, swaying and shaking,
 * legs unsteady.</li>
 * <li><b>The real animal's answer</b> after: backing off flat and low, rearing, skittering, veering away.</li>
 * </ul>
 * The whole body is moved on the pose stack (any model: vanilla, Mo' Creatures ports, Blockbench and GeckoLib); vanilla-rigged
 * models also move their head and legs (found by part name, as {@code HitReactionsClient} does). Knocked down is drawn by
 * {@code DownedPose}. Off under Reduced motion's zero, scaled by it otherwise.
 */
public final class BeastMomentsClient {
	/** This frame's beast moments, 0-1 each (0: none), and the age (ticks) for the sways. */
	public record Moment(float tell, float lunge, boolean heavy, float jolt, float recoil, float stun, BeastMoments.@Nullable Kind react,
		float reactW, float reactT, float age, float width, float height, BodyPlan plan) {
	}

	public static final RenderStateDataKey<Moment> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:beast_moment");

	/** The wind-up: ticks it takes to settle into the crouch/rear, and the last ticks that snap forward into the blow. */
	static final float SETTLE = 5.0F, LUNGE = 3.0F;
	/** A small beast's crouch: how low (share of its height), nose down (degrees), drawn back (share of its width). */
	static final float CROUCH_SINK = 0.12F, CROUCH_PITCH = 9.0F, CROUCH_BACK = 0.18F;
	/** A big beast rearing on its hind end (degrees); a bug lifting its front; a flier pulling up; a slime's squash. */
	static final float REAR_PITCH = 26.0F, BUG_PITCH = 18.0F, FLY_PITCH = 16.0F, SQUASH = 0.2F;
	/** The snap into the blow: forward (share of width), nose down (degrees). */
	static final float LUNGE_AHEAD = 0.3F, LUNGE_PITCH = 10.0F;
	/** A red (heavy) tell goes this much deeper. */
	static final float HEAVY_MORE = 1.4F;
	/** The hard-hit jolt: how big a blow counts (share of most health, and at least this much damage), its length (ms), how far it rocks back (degrees, share of width). */
	static final float BIG_SHARE = 0.15F, BIG_LEAST = 4.0F, JOLT_PITCH = 14.0F, JOLT_BACK = 0.2F;
	static final long JOLT_MS = 450L;
	/** Parried: the head thrown back (degrees), a step back (share of width). Stunned: the sway and roll (degrees), how low. */
	static final float RECOIL_PITCH = 16.0F, RECOIL_BACK = 0.25F, STUN_SWAY = 11.0F, STUN_ROLL = 7.0F, STUN_SINK = 0.06F, STUN_NOD = 6.0F;
	/** The answers: backing off flat (how low, nose down), rearing (degrees, up then down), a skitter's lift, a veer's tilt. */
	static final float BACK_SINK = 0.16F, BACK_PITCH = 8.0F, REAR_UP = 38.0F, SKITTER_LIFT = 12.0F, VEER_TILT = 22.0F;

	private record Jolt(float strength, long start) {
	}

	private record Rig(@Nullable ModelPart head, ModelPart[] front, ModelPart[] hind) {
	}

	private static final ModelPart[] NONE = new ModelPart[0];
	private static final Map<Integer, Jolt> JOLTS = new HashMap<>();
	private static final Map<Model<?>, Rig> RIGS = new WeakHashMap<>();

	private BeastMomentsClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			long now = Util.getMillis();
			for (Iterator<Jolt> it = JOLTS.values().iterator(); it.hasNext();) {
				if (now - it.next().start() >= JOLT_MS) {
					it.remove();
				}
			}
		});
	}

	/** A blow landed on {@code entity} for {@code taken} damage (Fiery's "hurt" cue): a beast rocks with a big one. */
	public static void hurt(LivingEntity entity, float taken) {
		if (!BeastMoments.beast(entity)) {
			return;
		}
		float big = Math.max(BIG_LEAST, entity.getMaxHealth() * BIG_SHARE);
		if (taken < big) {
			return;
		}
		JOLTS.put(entity.getId(), new Jolt(KMth.clamp(taken / (big * 2.5F), 0.45F, 1.0F), Util.getMillis()));
	}

	/** From the renderer's extract: this frame's moments on a beast, or none. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		state.setData(KEY, null);
		if (!BeastMoments.beast(entity) || !entity.isAlive() || MotionSettings.reactionNow() <= 0.0F) {
			return;
		}
		long tick = entity.level().getGameTime();
		float now = tick + partialTicks;
		float tell = 0.0F, lunge = 0.0F;
		boolean heavy = false;
		BeastMoments.Tell t = entity.getAttached(BeastMoments.TELL);
		if (t != null && t.on(tick)) {
			float in = now - t.at(), left = t.at() + t.ticks() - now;
			heavy = t.heavy();
			tell = smooth(KMth.clamp(in / SETTLE, 0.0F, 1.0F));
			if (left < LUNGE) {
				lunge = smooth(KMth.clamp(1.0F - left / LUNGE, 0.0F, 1.0F));
				tell *= 1.0F - lunge;
			}
		}
		float recoil = 0.0F, stun = 0.0F;
		FieryCombat.State pose = entity.getAttached(FieryCombat.STATE);
		if (pose != null && pose.ticks() > 0) {
			float p = (now - pose.at()) / pose.ticks();
			if (p >= 0.0F && p < 1.0F) {
				if ("recoil".equals(pose.action())) {
					recoil = bump(p, 0.12F, 0.45F);
				} else if ("stunned".equals(pose.action()) || "posture_broken".equals(pose.action())) {
					stun = bump(p, 0.1F, 0.8F);
				}
			}
		}
		BeastMoments.Kind react = null;
		float reactW = 0.0F, reactT = 0.0F;
		BeastMoments.React r = entity.getAttached(BeastMoments.REACT);
		if (r != null && r.ticks() > 0) {
			float p = (now - r.at()) / r.ticks();
			if (p >= 0.0F && p < 1.0F) {
				react = r.what();
				reactT = p;
				reactW = bump(p, 0.15F, 0.75F);
			}
		}
		Jolt jolt = JOLTS.get(entity.getId());
		float j = 0.0F;
		if (jolt != null) {
			long age = Util.getMillis() - jolt.start();
			j = jolt.strength() * (age < 60L ? age / 60.0F : (float)Math.exp(-(age - 60L) / 140.0F) * (1.0F - age / (float)JOLT_MS));
			j = Math.max(0.0F, j);
		}
		if (tell <= 0.0F && lunge <= 0.0F && recoil <= 0.0F && stun <= 0.0F && react == null && j <= 0.0F) {
			return;
		}
		float scale = Math.min(1.0F, MotionSettings.reactionNow());
		state.setData(KEY, new Moment(tell * scale, lunge * scale, heavy, j * scale, recoil * scale, stun * scale, react, reactW * scale, reactT,
			state.ageInTicks, entity.getBbWidth(), entity.getBbHeight(), BodyPlan.of(entity)));
	}

	/** After the body's been turned to face its way: the whole body crouched, reared, rocked, swayed (about its feet). */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		Moment m = state.getData(KEY);
		if (m == null || state.deathTime > 0.0F || PoseTakeover.mobPosedOtherwise(state)) {
			return;
		}
		// in this frame the beast faces -z: its hind end at +z, its front at -z
		float w = m.width(), h = m.height();
		float deep = m.heavy() ? HEAVY_MORE : 1.0F;
		if (m.tell() > 0.0F) {
			float s = m.tell() * deep;
			switch (m.plan()) {
				case ARTHROPOD -> rearAbout(poseStack, w, BUG_PITCH * s);
				case FLYER -> {
					poseStack.translate(0.0F, h * 0.1F * s, w * CROUCH_BACK * s);
					rearAbout(poseStack, w, FLY_PITCH * s);
				}
				case SIMPLE -> squash(poseStack, SQUASH * s);
				default -> {
					if (big(m)) {
						rearAbout(poseStack, w, REAR_PITCH * s);
					} else {
						poseStack.translate(0.0F, -h * CROUCH_SINK * s, w * CROUCH_BACK * s);
						noseDown(poseStack, w, CROUCH_PITCH * s);
					}
				}
			}
		}
		if (m.lunge() > 0.0F) {
			float s = m.lunge() * deep;
			poseStack.translate(0.0F, 0.0F, -w * LUNGE_AHEAD * s);
			if (m.plan() == BodyPlan.SIMPLE) {
				squash(poseStack, -SQUASH * 0.6F * s);
			} else {
				noseDown(poseStack, w, LUNGE_PITCH * s);
			}
		}
		if (m.jolt() > 0.0F) {
			poseStack.translate(0.0F, 0.0F, w * JOLT_BACK * m.jolt());
			rearAbout(poseStack, w, JOLT_PITCH * m.jolt());
		}
		if (m.recoil() > 0.0F) {
			poseStack.translate(0.0F, 0.0F, w * RECOIL_BACK * m.recoil());
			rearAbout(poseStack, w, RECOIL_PITCH * m.recoil());
		}
		if (m.stun() > 0.0F) {
			float s = m.stun();
			poseStack.translate(0.0F, -h * STUN_SINK * s, 0.0F);
			poseStack.rotate(Axis.YP.rotationDegrees(STUN_SWAY * s * Mth.sin(m.age() * 0.33F)));
			poseStack.rotate(Axis.ZP.rotationDegrees(STUN_ROLL * s * Mth.sin(m.age() * 0.51F + 1.3F)));
			noseDown(poseStack, w, STUN_NOD * s * (0.6F + 0.4F * Mth.sin(m.age() * 0.21F)));
		}
		if (m.react() != null && m.reactW() > 0.0F) {
			float s = m.reactW();
			switch (m.react()) {
				case BACK -> {
					poseStack.translate(0.0F, -h * BACK_SINK * s, 0.0F);
					noseDown(poseStack, w, BACK_PITCH * s);
				}
				case REAR -> rearAbout(poseStack, w, REAR_UP * Mth.sin(Mth.PI * KMth.clamp(m.reactT() * 1.15F, 0.0F, 1.0F)));
				case SKITTER -> rearAbout(poseStack, w, SKITTER_LIFT * s * (0.8F + 0.2F * Mth.sin(m.age() * 2.1F)));
				case VEER -> poseStack.rotate(Axis.ZP.rotationDegrees(VEER_TILT * s));
			}
		}
	}

	/**
	 * Right after a vanilla-rigged model animates: its head and legs follow the body (a crouch reaches the forelegs ahead and
	 * drops the head, a rear lifts the forelegs, a stun hangs and shakes the head, backing off holds the head low).
	 */
	public static void applyModel(Model<?> model, Object stateObject) {
		if (!(stateObject instanceof LivingEntityRenderState state) || model instanceof HumanoidModel<?>
			|| com.jaymoskitchen.client.ragdoll.PackRig.of(model)) {
			return;
		}
		Moment m = state.getData(KEY);
		if (m == null || state.deathTime > 0.0F || PoseTakeover.mobPosedOtherwise(state)) {
			return;
		}
		Rig rig = RIGS.computeIfAbsent(model, BeastMomentsClient::rig);
		float deep = m.heavy() ? HEAVY_MORE : 1.0F;
		if (m.tell() > 0.0F) {
			float s = m.tell() * deep;
			if (big(m) || m.plan() == BodyPlan.ARTHROPOD) {
				// forelegs up off the ground, the head up
				turnAll(rig.front(), -1.0F * s);
				turn(rig.head(), -0.35F * s, 0.0F);
			} else {
				// forelegs reaching ahead, haunches gathered, the head low and level with the foe
				turnAll(rig.front(), -0.45F * s);
				turnAll(rig.hind(), 0.35F * s);
				turn(rig.head(), 0.25F * s, 0.0F);
			}
		}
		if (m.lunge() > 0.0F) {
			turnAll(rig.front(), -0.7F * m.lunge());
			turnAll(rig.hind(), 0.5F * m.lunge());
			turn(rig.head(), 0.2F * m.lunge(), 0.0F);
		}
		if (m.jolt() > 0.0F) {
			turn(rig.head(), -0.5F * m.jolt(), 0.0F);
		}
		if (m.recoil() > 0.0F) {
			turn(rig.head(), -0.6F * m.recoil(), 0.0F);
			turnAll(rig.front(), -0.4F * m.recoil());
		}
		if (m.stun() > 0.0F) {
			float s = m.stun();
			turn(rig.head(), 0.45F * s, 0.45F * s * Mth.sin(m.age() * 0.9F));
			for (int i = 0; i < rig.front().length; i++) {
				rig.front()[i].zRot += (i % 2 == 0 ? 0.25F : -0.25F) * s;
			}
		}
		if (m.react() != null && m.reactW() > 0.0F) {
			float s = m.reactW();
			switch (m.react()) {
				case BACK -> turn(rig.head(), 0.4F * s, 0.0F);
				case REAR -> {
					float up = Mth.sin(Mth.PI * KMth.clamp(m.reactT() * 1.15F, 0.0F, 1.0F));
					turnAll(rig.front(), -1.3F * up);
					turn(rig.head(), -0.45F * up, 0.0F);
				}
				case SKITTER -> turnAll(rig.front(), -0.6F * s * (0.7F + 0.3F * Mth.sin(m.age() * 2.1F)));
				case VEER -> {
				}
			}
		}
	}

	/** A big four-legged beast (rears rather than crouches), by {@link BeastMoments#kind}'s sizes. */
	private static boolean big(Moment m) {
		return m.plan() == BodyPlan.QUADRUPED && (m.width() >= BeastMoments.REAR_WIDTH || m.height() >= BeastMoments.REAR_HEIGHT);
	}

	/** Pitches the front up about the hind end. */
	private static void rearAbout(PoseStack poseStack, float width, float degrees) {
		float back = width * 0.5F;
		poseStack.translate(0.0F, 0.0F, back);
		poseStack.rotate(Axis.XP.rotationDegrees(degrees));
		poseStack.translate(0.0F, 0.0F, -back);
	}

	/** Pitches the nose down about the front end. */
	private static void noseDown(PoseStack poseStack, float width, float degrees) {
		float front = width * 0.5F;
		poseStack.translate(0.0F, 0.0F, -front);
		poseStack.rotate(Axis.XP.rotationDegrees(-degrees));
		poseStack.translate(0.0F, 0.0F, front);
	}

	/** Squashed flat and wide ({@code s} above 0) or stretched up thin (below 0), on its feet. */
	private static void squash(PoseStack poseStack, float s) {
		poseStack.scale(1.0F + s * 0.5F, 1.0F - s, 1.0F + s * 0.5F);
	}

	private static void turn(@Nullable ModelPart part, float x, float y) {
		if (part != null) {
			part.xRot += x;
			part.yRot += y;
		}
	}

	private static void turnAll(ModelPart[] parts, float x) {
		for (ModelPart part : parts) {
			part.xRot += x;
		}
	}

	/** Up fast, held, eased out over the last of it. */
	private static float bump(float p, float in, float holdTo) {
		float e = p < in ? p / in : p < holdTo ? 1.0F : 1.0F - (p - holdTo) / (1.0F - holdTo);
		return smooth(KMth.clamp(e, 0.0F, 1.0F));
	}

	private static float smooth(float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	private static Rig rig(Model<?> model) {
		ModelPart root = model.root();
		ModelPart head = root.hasChild("head") ? root.getChild("head") : null;
		ModelPart[] front = found(root, "right_front_leg", "left_front_leg");
		ModelPart[] hind = found(root, "right_hind_leg", "left_hind_leg");
		return new Rig(head, front, hind);
	}

	private static ModelPart[] found(ModelPart root, String... names) {
		int n = 0;
		ModelPart[] all = new ModelPart[names.length];
		for (String name : names) {
			if (root.hasChild(name)) {
				all[n++] = root.getChild(name);
			}
		}
		return n == 0 ? NONE : java.util.Arrays.copyOf(all, n);
	}
}
