package com.jaymospowers.client.fight;

import com.google.common.collect.MapMaker;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.mortal.gravitas.ChargedPunch;
import com.jaymospowers.mortal.gravitas.ChargedPunch.Wind;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Draws the Solmeri's charged punch ({@link ChargedPunch}) on whoever throws it, in combat mode or out of it, from our own clips
 * ({@code assets/jaymospowers/fight/clips/charged_punch.json}, {@code tools/gen_charged_punch.py}): the arm drawn back in one of three
 * ways and tightening while it is held, trembling once it is full; let go, through its mark; held there a beat; on through and home.
 * It goes over the body through {@link SwingPose} (both fists, bent elbows, the torso) with a stance of its own in the legs, eased in
 * from and out to however the body was. With something in the main hand and nothing in the other, the other hand throws it. In your
 * own view the same clips have places of their own for the fists, so both the drawn-back arm and the punch are before your eyes.
 * <p>
 * Costs nothing for a body with no punch on it but one look for the attachment.
 */
public final class ChargedPunchPose {
	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");
	private static final String FILE = "/assets/jaymospowers/fight/clips/charged_punch.json";
	private static final String[] NAMES = {"coil", "overhand", "rising"};
	/** Ticks to ease in from the body's own pose, out again at the end, and out when it is knocked loose; from one way to another. */
	private static final float IN = 3.0F, OUT = 6.0F, LOOSE = 4.0F, TURN = 5.0F;
	/** How much of the strike's size a half-drawn one has. */
	private static final float HALF = 0.8F;
	/** The tremble of a full one (pixels, degrees) and how fast it shakes. */
	private static final float SHAKE = 0.16F, SHAKE_TURN = 0.9F, SHAKE_BEAT = 2.9F;

	/** One way of throwing it: drawn back and let go, for others' eyes and your own, and the legs under them. */
	private record Take(BodyClips.Clip wind, BodyClips.Clip strike, BodyClips.Clip ownWind, BodyClips.Clip ownStrike, float[][] windLegs, float[][] strikeLegs) {
	}

	/** What one body's punch looked like last, by its own clock (its {@code tickCount}, so it runs as smoothly as the body does). */
	private static final class Seen {
		Wind wind;
		float began, turned, let = -1.0F, gone = -1.0F;
		float weight;
		final float[] pose = new float[BodyClips.CHANNELS], legs = new float[3];
		int hand;

		Seen(Wind wind) {
			this.wind = wind;
		}
	}

	private static final Map<LivingEntity, Seen> SEEN = new MapMaker().weakKeys().makeMap();
	private static Take @Nullable [] takes;

	private ChargedPunchPose() {
	}

	private static Take[] takes() {
		if (takes == null) {
			takes = new Take[0];
			try (InputStream in = ChargedPunchPose.class.getResourceAsStream(FILE)) {
				JsonObject data = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				Take[] read = new Take[NAMES.length];
				for (int i = 0; i < NAMES.length; i++) {
					JsonObject take = data.getAsJsonObject(NAMES[i]);
					read[i] = new Take(clip(take, "wind"), clip(take, "strike"), clip(take, "own_wind"), clip(take, "own_strike"),
						legs(take, "wind_legs"), legs(take, "strike_legs"));
				}
				takes = read;
			} catch (Exception e) {
				LOG.error("Couldn't read the charged punch's clips at {}", FILE, e);
			}
		}
		return takes;
	}

	private static BodyClips.Clip clip(JsonObject take, String name) {
		return BodyClips.clip(take.getAsJsonArray(name));
	}

	private static float[][] legs(JsonObject take, String name) {
		return new Gson().fromJson(take.get(name), float[][].class);
	}

	// ---- extract ------------------------------------------------------------------------------------------------------

	/** Once a frame for each body drawn, after its fight pose: the punch laid over that, if it has one. */
	public static void extract(LivingEntity entity, HumanoidRenderState state, float partial) {
		Wind wind = entity.getAttached(ChargedPunch.WIND);
		if (wind == null && (SEEN.isEmpty() || !SEEN.containsKey(entity))) {
			return;
		}
		float tick = entity.tickCount + partial;
		Seen seen = follow(entity, wind, tick);
		if (seen == null || state.isVisuallySwimming || state.isFallFlying || state.deathTime > 0.0F || state.pose != Pose.STANDING && state.pose != Pose.CROUCHING) {
			return;
		}
		boolean own = own(entity);
		if (!sample(seen, tick, own)) {
			return;
		}
		boolean other = !entity.getMainHandItem().isEmpty() && entity.getOffhandItem().isEmpty();
		seen.hand = (state.mainArm == HumanoidArm.RIGHT ? 1 : -1) * (other ? -1 : 1);
		boolean slim = state instanceof AvatarRenderState avatar && avatar.skin != null && avatar.skin.model() == PlayerModelType.SLIM;
		SwingPose.Posed posed = new SwingPose.Posed(seen.pose.clone(), seen.hand, slim, state.yRot, state.xRot, Grip.FISTS, false, false);
		posed.weight = seen.weight;
		posed.legs = seen.legs.clone();
		posed.ownView = own;
		posed.rig.ownView = own;
		posed.mainWeapon = false;
		posed.under = state.getData(SwingPose.KEY);
		state.setData(SwingPose.KEY, posed);
	}

	private static boolean own(LivingEntity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
	}

	/** The punch on {@code entity} as last seen, brought up to {@code wind}; null once it's over. */
	private static @Nullable Seen follow(LivingEntity entity, @Nullable Wind wind, float tick) {
		Seen seen = SEEN.get(entity);
		if (wind == null) {
			if (seen == null) {
				return null;
			}
			if (seen.gone < 0.0F) {
				seen.gone = tick;
			}
			if (tick - seen.gone > LOOSE || seen.let >= 0.0F && tick - seen.let > ChargedPunch.HOME) {
				SEEN.remove(entity);
				return null;
			}
			return seen;
		}
		if (seen == null || seen.wind.start() != wind.start()) {
			// (one already under way when it comes into view starts where it is)
			float age = Mth.clamp(entity.level().getGameTime() - wind.start(), 0L, 200L);
			seen = new Seen(wind);
			seen.began = tick - (age > 5.0F ? age : 0.0F);
			seen.turned = seen.began - TURN;
			SEEN.put(entity, seen);
		}
		if (wind.take() != seen.wind.take()) {
			seen.turned = tick;
		}
		if (wind.let() >= 0L && seen.let < 0.0F) {
			float age = entity.level().getGameTime() - wind.let();
			seen.let = tick - (age > 4.0F ? age : 0.0F);
		}
		seen.wind = wind;
		return seen;
	}

	private static final float[] WOUND = new float[BodyClips.CHANNELS], FROM = new float[BodyClips.CHANNELS], WOUND_LEGS = new float[3], FROM_LEGS = new float[3];

	/** The pose at {@code tick} into {@code seen}; false if there is nothing to show. */
	private static boolean sample(Seen seen, float tick, boolean own) {
		Take[] takes = takes();
		if (takes.length == 0) {
			return false;
		}
		Wind wind = seen.wind;
		Take take = takes[Mth.clamp(wind.take(), 0, takes.length - 1)], before = takes[Mth.clamp(wind.before(), 0, takes.length - 1)];
		float drawn = Math.min((seen.let < 0.0F ? tick - seen.began : seen.let - seen.began) * wind.pace(), take.wind.duration());
		wound(take, drawn, own, seen.pose, seen.legs);
		float turning = (tick - seen.turned) / TURN;
		if (take != before && turning < 1.0F) {
			wound(before, drawn, own, FROM, FROM_LEGS);
			mix(seen.pose, FROM, 1.0F - smooth(turning));
			mix(seen.legs, FROM_LEGS, 1.0F - smooth(turning));
		}
		seen.weight = smooth((tick - seen.began) / IN);
		if (seen.let >= 0.0F) {
			float since = tick - seen.let;
			BodyClips.Clip strike = own ? take.ownStrike : take.strike;
			if (since > strike.duration()) {
				return false;
			}
			// (let go from wherever it had got to: the clip's own wound pose stands for that and gives way to it)
			System.arraycopy(seen.pose, 0, FROM, 0, FROM.length);
			System.arraycopy(seen.legs, 0, FROM_LEGS, 0, FROM_LEGS.length);
			strike.sample(since, seen.pose);
			legs(take.strikeLegs, since, seen.legs);
			strike.sample(0.0F, WOUND);
			legs(take.strikeLegs, 0.0F, WOUND_LEGS);
			float left = 1.0F - Mth.clamp(since / ChargedPunch.HIT, 0.0F, 1.0F);
			for (int i = 1; i < WOUND.length; i++) {
				seen.pose[i] += (FROM[i] - WOUND[i]) * left;
			}
			for (int i = 0; i < WOUND_LEGS.length; i++) {
				seen.legs[i] += (FROM_LEGS[i] - WOUND_LEGS[i]) * left;
			}
			if (wind.stage() == 0) {
				// (half drawn: a smaller punch, back toward the guard it ends in)
				strike.sample(strike.duration(), WOUND);
				float small = (1.0F - HALF) * (1.0F - left);
				mix(seen.pose, WOUND, small);
				for (int i = 0; i < seen.legs.length; i++) {
					seen.legs[i] *= 1.0F - small;
				}
			}
			seen.weight = Math.max(seen.weight, 1.0F - left) * smooth((strike.duration() - since) / OUT);
		} else if (drawn >= ChargedPunch.FULL) {
			float shake = Mth.sin(tick * SHAKE_BEAT) * (0.6F + 0.4F * Math.min(1.0F, (drawn - ChargedPunch.FULL) / 40.0F));
			seen.pose[BodyClips.REACH] += shake * SHAKE;
			seen.pose[BodyClips.REACH_LIFT] += shake * SHAKE_TURN;
			seen.pose[BodyClips.REACH_YAW] += Mth.cos(tick * SHAKE_BEAT * 0.8F) * SHAKE_TURN;
		}
		if (seen.gone >= 0.0F) {
			seen.weight *= 1.0F - smooth((tick - seen.gone) / LOOSE);
		}
		return seen.weight > 0.001F;
	}

	private static void wound(Take take, float drawn, boolean own, float[] pose, float[] legs) {
		(own ? take.ownWind : take.wind).sample(drawn, pose);
		legs(take.windLegs, drawn, legs);
	}

	private static void legs(float[][] keys, float tick, float[] out) {
		int i = 0;
		while (i < keys.length - 2 && keys[i + 1][0] < tick) {
			i++;
		}
		float t = Mth.clamp((tick - keys[i][0]) / (keys[i + 1][0] - keys[i][0]), 0.0F, 1.0F);
		for (int j = 0; j < 3; j++) {
			out[j] = Mth.lerp(t, keys[i][j + 1], keys[i + 1][j + 1]);
		}
	}

	private static void mix(float[] pose, float[] to, float amount) {
		for (int i = 0; i < pose.length; i++) {
			pose[i] = Mth.lerp(amount, pose[i], to[i]);
		}
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	// ---- apply --------------------------------------------------------------------------------------------------------

	/** Lays the punch over the parts, through {@link SwingPose#lay}: the legs' stance, then as much of it all as shows. */
	static void apply(HumanoidRenderState state, SwingPose.Posed posed, ModelPart... parts) {
		ModelPart head = parts[0], body = parts[1], rightArm = parts[2], leftArm = parts[3], rightLeg = parts[4], leftLeg = parts[5];
		boolean whole = posed.weight >= 0.999F;
		BodyRig.Part[] stood = null, under = null;
		float underRight = 0.0F, underLeft = 0.0F;
		if (!whole) {
			stood = taken(parts);
			if (posed.under != null) {
				SwingPose.lay(state, posed.under, head, body, rightArm, leftArm, rightLeg, leftLeg);
				under = taken(parts);
				underRight = posed.under.hold == Grip.FISTS ? posed.under.rig.rightArm.bend : 0.0F;
				underLeft = posed.under.hold == Grip.FISTS ? posed.under.rig.leftArm.bend : 0.0F;
				for (int i = 0; i < parts.length; i++) {
					SwingPose.write(stood[i], parts[i]);
				}
			}
		}
		SwingPose.lay(state, posed, head, body, rightArm, leftArm, rightLeg, leftLeg);
		stance(state, posed, parts);
		if (whole) {
			return;
		}
		BodyRig.Part[] from = under == null ? stood : under;
		for (int i = 0; i < parts.length; i++) {
			ModelPart part = parts[i];
			BodyRig.Part was = from[i];
			part.x = Mth.lerp(posed.weight, was.x, part.x);
			part.y = Mth.lerp(posed.weight, was.y, part.y);
			part.z = Mth.lerp(posed.weight, was.z, part.z);
			part.xRot = turn(posed.weight, was.xRot, part.xRot);
			part.yRot = turn(posed.weight, was.yRot, part.yRot);
			part.zRot = turn(posed.weight, was.zRot, part.zRot);
		}
		posed.rig.rightArm.bend = Mth.lerp(posed.weight, underRight, posed.rig.rightArm.bend);
		posed.rig.leftArm.bend = Mth.lerp(posed.weight, underLeft, posed.rig.leftArm.bend);
	}

	private static float turn(float amount, float from, float to) {
		return from + Mth.wrapDegrees((to - from) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * amount;
	}

	private static BodyRig.Part[] taken(ModelPart[] parts) {
		BodyRig.Part[] out = new BodyRig.Part[parts.length];
		for (int i = 0; i < parts.length; i++) {
			SwingPose.read(parts[i], out[i] = new BodyRig.Part());
		}
		return out;
	}

	/** The legs planted wide and the body sunk between them, less the faster they walk; the leg across from the fist goes in front. */
	private static void stance(HumanoidRenderState state, SwingPose.Posed posed, ModelPart[] parts) {
		if (state.isPassenger || posed.legs == null) {
			return;
		}
		float planted = 1.0F - Mth.clamp(state.walkAnimationSpeed * 1.4F, 0.0F, 0.85F);
		ModelPart front = posed.hand > 0 ? parts[5] : parts[4], back = posed.hand > 0 ? parts[4] : parts[5];
		front.xRot = Mth.lerp(planted, front.xRot, -posed.legs[0] * Mth.DEG_TO_RAD);
		back.xRot = Mth.lerp(planted, back.xRot, -posed.legs[1] * Mth.DEG_TO_RAD);
		if (posed.ownView) {
			return;
		}
		float widest = Math.max(Math.abs(posed.legs[0]), Math.abs(posed.legs[1])) * Mth.DEG_TO_RAD;
		float sunk = 12.0F * (1.0F - Mth.cos(widest)) * planted * (state.isCrouching ? 0.4F : 1.0F) - posed.legs[2];
		for (ModelPart part : parts) {
			part.y += sunk;
		}
	}

	// ---- the hands with no body drawn ----------------------------------------------------------------------------------

	/**
	 * Your own punch for the bare first-person hands ({@code FirstPersonArms}, without First-person Model): how far back the arm is
	 * (0-1), how far through (0-1), how much of it shows, which way it's thrown and whether the main hand throws it; or null.
	 */
	public static @Nullable Hands hands(LocalPlayer self, float partial) {
		Seen seen = SEEN.isEmpty() && !self.hasAttached(ChargedPunch.WIND) ? null : follow(self, self.getAttached(ChargedPunch.WIND), self.tickCount + partial);
		if (seen == null) {
			return null;
		}
		float tick = self.tickCount + partial;
		if (!sample(seen, tick, true)) {
			return null;
		}
		float since = seen.let < 0.0F ? 0.0F : tick - seen.let;
		float through = seen.let < 0.0F ? 0.0F : Math.min(1.0F, since / ChargedPunch.HIT);
		boolean other = !self.getMainHandItem().isEmpty() && self.getOffhandItem().isEmpty();
		return new Hands(smooth((tick - seen.began) / 12.0F), through * through, seen.weight, seen.wind.take(), !other);
	}

	/** @see #hands */
	public record Hands(float back, float through, float weight, int take, boolean main) {
	}
}
