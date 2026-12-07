package com.jaymospowers.client.fx;

import com.jaymospowers.client.KeyframeClip;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Ported Bedrock elemental casting poses from GlitchyTurtle's Avatar Addon (GPL-3.0), loaded lazily through
 * {@link KeyframeClip} and blended onto vanilla humanoid models ({@link HumanoidModel}).
 */
public final class AvatarCastingPoses {
	public static final @Nullable KeyframeClip WATER_PUSH = load("avatar_water", "animation.water.push");
	public static final @Nullable KeyframeClip WATER_WHIP = load("avatar_water", "animation.water.whip");
	public static final @Nullable KeyframeClip WATER_SPEAR = load("avatar_water", "animation.water.spear");
	public static final @Nullable KeyframeClip WATER_SHOCKWAVE = load("avatar_water", "animation.water.shockwave");
	public static final @Nullable KeyframeClip WATER_HEALING = load("avatar_water", "animation.water.healing");

	public static final @Nullable KeyframeClip AIR_PUSH = load("avatar_air", "animation.air.push");
	public static final @Nullable KeyframeClip AIR_BLAST = load("avatar_air", "animation.air.blast");
	public static final @Nullable KeyframeClip AIR_SHOCKWAVE = load("avatar_air", "animation.air.shockwave");
	public static final @Nullable KeyframeClip AIR_TORNADO = load("avatar_air", "animation.air.tornado");

	public static final @Nullable KeyframeClip EARTH_SPIKES = load("avatar_earth", "animation.earth.spikes");
	public static final @Nullable KeyframeClip EARTH_PUSH = load("avatar_earth", "animation.earth.push");
	public static final @Nullable KeyframeClip EARTH_SHOCKWAVE = load("avatar_earth", "animation.earth.shockwave");

	public static final @Nullable KeyframeClip FIRE_PUSH = load("avatar_fire", "animation.fire.push");
	public static final @Nullable KeyframeClip FIRE_BLAST = load("avatar_fire", "animation.fire.blast");
	public static final @Nullable KeyframeClip FIRE_SHOCKWAVE = load("avatar_fire", "animation.fire.shockwave");

	private AvatarCastingPoses() {
	}

	private static @Nullable KeyframeClip load(String file, String animation) {
		return KeyframeClip.load("jaymospowers", file, animation);
	}

	/**
	 * Blends {@code clip}'s bone rotations at progress {@code share} (0..1) onto {@code model} with {@code weight}
	 * (0..1). Returns true if the clip was present and applied.
	 */
	public static boolean apply(HumanoidModel<?> model, @Nullable KeyframeClip clip, float share, float weight) {
		if (clip == null || weight <= 0.001F) {
			return false;
		}
		float w = Mth.clamp(weight, 0.0F, 1.0F);
		float s = Mth.clamp(share, 0.0F, 1.0F);
		blend(model.rightArm, clip, "rightArm", s, w);
		blend(model.leftArm, clip, "leftArm", s, w);
		if (clip.has("body")) {
			blend(model.body, clip, "body", s, w);
		} else if (clip.has("waist")) {
			blend(model.body, clip, "waist", s, w);
		}
		blend(model.head, clip, "head", s, w);
		blend(model.rightLeg, clip, "rightLeg", s, w);
		blend(model.leftLeg, clip, "leftLeg", s, w);
		return true;
	}

	private static void blend(ModelPart part, KeyframeClip clip, String bone, float share, float weight) {
		if (!clip.has(bone)) {
			return;
		}
		part.xRot = Mth.lerp(weight, part.xRot, clip.partX(bone, share));
		part.yRot = Mth.lerp(weight, part.yRot, clip.partY(bone, share));
		part.zRot = Mth.lerp(weight, part.zRot, clip.partZ(bone, share));
	}
}
