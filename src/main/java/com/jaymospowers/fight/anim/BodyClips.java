package com.jaymospowers.fight.anim;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A weapon's body clips, in Cleave's third-person format (adapted from DH1120's Cleave, MIT; see ports/cleave/PORT.md):
 * each key is a time in ticks and the channels that say where the torso, head, hands, blade and legs are, which
 * {@link BodyRig} turns into the body's pose and the blade's place. The same numbers draw the swing on every client and
 * sweep the blade on the server, so a blow lands where it is seen.
 *
 * <p>The clips are read from the jar ({@code assets/jaymospowers/fight/clips/<weapon>.json}), on both sides.
 */
public final class BodyClips {
	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");

	/**
	 * How far {@code motion} has your own view round {@code time} ticks into it (degrees, to the right): a kick that turns the
	 * body right round takes the view with it, the head whipping ahead of the hips so your eyes are back on the foe as it lands.
	 */
	public static float viewTurn(Motion motion, float time) {
		float way = motion == Motion.TORNADO_KICK || motion == Motion.DRAGON_FIST ? -360.0F : 360.0F;
		float from = motion == Motion.DRAGON_FIST ? 5.0F : 0.4F, to = motion == Motion.DRAGON_FIST ? 9.6F : 4.7F;
		return switch (motion) {
			case BACK_KICK, HOOK_KICK, TORNADO_KICK, DRAGON_FIST -> {
				float share = Math.clamp((time - from) / (to - from), 0.0F, 1.0F);
				yield share >= 1.0F ? 0.0F : way * share * share * (3.0F - 2.0F * share);
			}
			default -> 0.0F;
		};
	}

	/** The moves a weapon's clips hold. The greatsword has all but the thirds; every style has the first seven and its strokes. */
	public enum Motion {
		EQUIP, IDLE, WALK, SPRINT, CROUCH_IDLE, CROUCH_WALK, AIRBORNE,
		GUARD_ENTER, GUARD_IDLE, GUARD_EXIT, GUARD_BASH,
		ATTACK_01, ATTACK_02, ATTACK_03, RECOVERY_01, RECOVERY_02, RECOVERY_03,
		AERIAL_ATTACK, AERIAL_ATTACK_COMBO, RISING_ATTACK, PLUNGE, PLUNGE_RECOVERY,
		ATTACK_04, RECOVERY_04, ATTACK_05, RECOVERY_05, ATTACK_06, RECOVERY_06,
		// the bare body's own: kicks, and the strokes a power's art adds to the fists
		ROUNDHOUSE, REAR_ROUNDHOUSE, BACK_KICK, TORNADO_KICK, FRONT_KICK, SIDE_KICK, AXE_KICK, HOOK_KICK, FLYING_SIDE_KICK, KNEE, LEG_SWEEP,
		CRESCENT_KICK, FLYING_DOUBLE_KICK, ELBOW, PALM, DOUBLE_PALM, DRAGON_FIST, LEAD_ELBOW, REAR_ELBOW, BACKFIST, BARE_RECOVERY
	}

	// Model pixels and degrees. Positive yaw turns toward the main hand, positive lift points up.
	public static final int TIME = 0, TWIST = 1, LEAN = 2, REACH_YAW = 3, REACH_LIFT = 4, REACH = 5;
	public static final int BLADE_YAW = 6, BLADE_LIFT = 7, ROLL = 8, STRIDE = 9, BRACE = 10;
	public static final int BANK = 11, HEAD_YAW = 12, HEAD_PITCH = 13;
	/**
	 * The legs, for kicks; a key without them leaves the legs to the walk. A leg lifted by LEG_LIFT degrees from hanging (90 is
	 * level) goes LEG_YAW degrees out to its own side of straight ahead; its knee is folded by LEG_FOLD, and LEG_ROLL turns
	 * the leg about its own line, so the shin folds down (0) or out to the side (90), as a roundhouse's does. The main leg is
	 * the main hand's side's. SPIN turns the whole body (degrees, the main side going back first) and RISE lifts it (pixels).
	 */
	public static final int MAIN_LEG = 14, OFF_LEG = 18, LEG_YAW = 0, LEG_LIFT = 1, LEG_FOLD = 2, LEG_ROLL = 3;
	public static final int SPIN = 22, RISE = 23, CHANNELS = 24;
	/** The channels a key must have; the rest are nothing when left out. */
	private static final int LEAST = 14;
	/**
	 * What some channels say for bare fists ({@link BodyRig.Grip#FISTS}). REACH_YAW, REACH_LIFT and REACH place the main fist
	 * from its own shoulder and these three the off one, each fist's yaw positive away from the body's middle. ELBOWS says
	 * whose elbow stands out to the side, as a hook's does: 0 the off arm's, 1 the main arm's, a half neither (both hang).
	 */
	public static final int OFF_YAW = BLADE_YAW, OFF_LIFT = BLADE_LIFT, OFF_REACH = ROLL, ELBOWS = BRACE;

	private BodyClips() {
	}

	/** {@code weapon}'s clips, or none (and a line in the log) if they're missing or broken. */
	public static Map<Motion, Clip> load(String weapon) {
		String file = "/assets/jaymospowers/fight/clips/" + weapon + ".json";
		try (InputStream in = BodyClips.class.getResourceAsStream(file)) {
			if (in == null) {
				LOG.error("No body clips at {}", file);
				return Map.of();
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return read(reader);
			}
		} catch (Exception e) {
			LOG.error("Couldn't read the body clips at {}", file, e);
			return Map.of();
		}
	}

	static Map<Motion, Clip> read(Reader reader) {
		Map<Motion, Clip> result = new EnumMap<>(Motion.class);
		Gson gson = new Gson();
		JsonObject data = gson.fromJson(reader, JsonObject.class);
		for (Motion motion : Motion.values()) {
			String key = motion.name().toLowerCase(Locale.ROOT);
			float[][] keys = gson.fromJson(data.get(key), float[][].class);
			if (keys == null && motion.ordinal() > Motion.AIRBORNE.ordinal()) {
				continue; // (a style without that move)
			}
			result.put(motion, checked(keys, key));
		}
		return result;
	}

	/** A clip of its own, from its keys as the files write them. */
	public static Clip clip(JsonArray keys) {
		return checked(new Gson().fromJson(keys, float[][].class), "a stroke");
	}

	private static Clip checked(float[][] keys, String key) {
		if (keys == null || keys.length < 2) {
			throw new IllegalArgumentException("Missing clip " + key);
		}
		float previous = -1;
		for (int i = 0; i < keys.length; i++) {
			if (keys[i] != null && keys[i].length >= LEAST && keys[i].length < CHANNELS) {
				keys[i] = java.util.Arrays.copyOf(keys[i], CHANNELS);
			}
			float[] frame = keys[i];
			if (frame == null || frame.length != CHANNELS || frame[TIME] <= previous || frame[REACH] <= 0 || frame[BRACE] < 0 || frame[BRACE] > 1) {
				throw new IllegalArgumentException("Bad key in " + key);
			}
			for (float value : frame) {
				if (!Float.isFinite(value)) {
					throw new IllegalArgumentException("Non-finite key in " + key);
				}
			}
			previous = frame[TIME];
		}
		if (keys[0][TIME] != 0) {
			throw new IllegalArgumentException("No first pose in " + key);
		}
		return new Clip(keys);
	}

	/** One clip: its keys, eased between with a monotone cubic so a swing flows through contact without overshooting a hold. */
	public static final class Clip {
		private final float[][] keys;
		private final float[][] slopes;

		Clip(float[][] keys) {
			this.keys = keys;
			this.slopes = new float[keys.length][CHANNELS];
			for (int i = 1; i < keys.length - 1; i++) {
				float[] a = keys[i - 1], b = keys[i], c = keys[i + 1];
				for (int j = 1; j < CHANNELS; j++) {
					float before = (b[j] - a[j]) / (b[TIME] - a[TIME]);
					float after = (c[j] - b[j]) / (c[TIME] - b[TIME]);
					if (before * after > 0) {
						this.slopes[i][j] = 2 * before * after / (before + after);
					}
				}
			}
		}

		/** How long it runs (ticks). */
		public float duration() {
			return this.keys[this.keys.length - 1][TIME];
		}

		/** The pose {@code tick} ticks in, into {@code pose} (channel 0 is left alone). */
		public void sample(float tick, float[] pose) {
			int i = 0;
			while (i < this.keys.length - 2 && this.keys[i + 1][TIME] < tick) {
				i++;
			}
			float[] a = this.keys[i], b = this.keys[i + 1];
			float span = b[TIME] - a[TIME];
			float t = Math.clamp((tick - a[TIME]) / span, 0.0F, 1.0F);
			float blend = t * t * (3 - 2 * t);
			float slope = span * t * (1 - t);
			for (int j = 1; j < CHANNELS; j++) {
				pose[j] = a[j] + (b[j] - a[j]) * blend + slope * ((1 - t) * this.slopes[i][j] - t * this.slopes[i + 1][j]);
			}
		}
	}
}
