package com.jaymospowers.client.wounds;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.combat.GroundFight;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17): "enemies attacking from the ground need some kind of animation for it, right now it's invisible". A
 * grounded mob's attack ({@link GroundFight#STRIKE}) drawn over how it lies, tripped ({@code TrippedPose}) or downed
 * ({@code DownedPose}): wound up through its tell, the blow snapped out as it lands, then drawn back.
 * <ul>
 * <li>Slash, low: up on the off elbow, the weapon arm thrown out wide and swept across at the shins.</li>
 * <li>Slash, chop: sat up, the weapon raised back over the head and brought down at the legs.</li>
 * <li>Sweep, hip: rolled onto a hip, one leg drawn out wide and swept round in a low arc at the ankles.</li>
 * <li>Sweep, scissor: both legs opened and snapped shut across the ankles.</li>
 * <li>A zombie's claw (an arm thrown out and raked back), grab (both arms reaching for the legs and pulling) and bite
 * (the head and shoulders lunging up at the legs).</li>
 * </ul>
 * Lying on the back, an arm or leg pitched forward (negative x) comes up off the ground toward the sky; face down, an arm
 * past straight ahead (beyond -PI) lifts up off the back.
 */
public final class GroundStrikePose {
	/** After the blow lands: how long it snaps out (ticks), and how long it's drawn back over. */
	static final float SNAP = 2.0F, RECOVER = 8.0F;

	/** This frame's attack: which ({@link GroundFight#SLASH_LOW}...), ticks since its wind-up began, and the wind-up's length. */
	public record Strike(int act, float t, float windup) {
	}

	public static final RenderStateDataKey<Strike> KEY = RenderStateDataKey.create(() -> "jaymospowers:ground_strike");

	private GroundStrikePose() {
	}

	/** {@code entity}'s attack from the ground this frame, or null if it isn't making one. */
	public static @Nullable Strike of(Entity entity, float partialTicks) {
		Long packed = entity.getAttached(GroundFight.STRIKE);
		if (packed == null) {
			return null;
		}
		int act = (int) (packed & 7L);
		float windup = Math.max(1L, (packed >> 3) & 31L);
		float t = entity.level().getGameTime() - (packed >> 8) + partialTicks;
		return t < 0.0F || t > windup + SNAP + RECOVER ? null : new Strike(act, t, windup);
	}

	/** How far wound up (0-1, through the tell), and how far out the blow is (0-1, after it). */
	private static float wind(Strike s) {
		if (s.t() < s.windup()) {
			return PoseBlend.smooth(s.t() / s.windup());
		}
		return 0.0F;
	}

	private static float out(Strike s) {
		float after = s.t() - s.windup();
		if (after < 0.0F) {
			return 0.0F;
		}
		if (after < SNAP) {
			return after / SNAP;
		}
		return 1.0F - PoseBlend.smooth(Mth.clamp((after - SNAP) / RECOVER, 0.0F, 1.0F));
	}

	/** How much of it shows: all of it through the wind-up and the blow, fading as it's drawn back. */
	private static float weight(Strike s) {
		float after = s.t() - s.windup() - SNAP;
		return Mth.clamp(s.t() / 2.0F, 0.0F, 1.0F) * (after <= 0.0F ? 1.0F : 1.0F - PoseBlend.smooth(Mth.clamp(after / RECOVER, 0.0F, 1.0F)) * 0.6F);
	}

	/** Laid over how the body lies ({@code onBack}, or face down). */
	public static void apply(PoseBlend.Frame f, Strike s, boolean onBack) {
		float w = weight(s), in = wind(s), hit = out(s);
		// (wound up, then the blow: where the limb goes from the wind-up to the end of the swing)
		float through = s.t() < s.windup() ? 0.0F : hit > 0.0F && s.t() - s.windup() < SNAP ? 1.0F : hit;
		switch (s.act()) {
			case GroundFight.SLASH_LOW -> {
				// up on the off elbow, the weapon arm out wide, then swept across low at the shins
				float x = onBack ? -1.25F : -2.45F;
				float z = s.t() < s.windup() ? 1.25F * in : Mth.lerp(through, 1.25F, -0.55F);
				f.mix(PoseBlend.RIGHT_ARM, x, 0.0F, z, w);
				f.mix(PoseBlend.LEFT_ARM, onBack ? 0.35F : -1.6F, 0.0F, -0.4F, w);
				f.mix(PoseBlend.HEAD, onBack ? 0.85F : -1.1F, 0.0F, 0.0F, w);
			}
			case GroundFight.SLASH_CHOP -> {
				// sat up (on the belly: pushed up on the off arm), the weapon raised back over the head, then down at the legs
				float raised = onBack ? -2.85F : -3.9F, down = onBack ? -0.55F : -2.55F;
				float x = s.t() < s.windup() ? Mth.lerp(in, onBack ? -1.0F : -2.4F, raised) : Mth.lerp(through, raised, down);
				f.mix(PoseBlend.RIGHT_ARM, x, 0.0F, 0.1F, w);
				f.mix(PoseBlend.LEFT_ARM, onBack ? 0.45F : -1.5F, 0.0F, -0.45F, w);
				f.mix(PoseBlend.HEAD, onBack ? 1.0F : -1.2F, 0.0F, 0.0F, w);
			}
			case GroundFight.SWEEP_HIP -> {
				// onto a hip: one leg drawn out wide and lifted, then swept round low across the ankles
				float z = s.t() < s.windup() ? 0.95F * in : Mth.lerp(through, 0.95F, -0.6F);
				f.mix(PoseBlend.RIGHT_LEG, onBack ? -0.45F : 0.35F, 0.0F, z, w);
				f.mix(PoseBlend.LEFT_LEG, onBack ? -0.15F : 0.1F, 0.0F, -0.1F, w);
				f.mix(PoseBlend.BODY, 0.0F, 0.25F * w * (in + through), 0.0F, w);
				f.mix(PoseBlend.RIGHT_ARM, onBack ? 0.2F : -1.7F, 0.0F, 0.6F, w);
			}
			case GroundFight.SWEEP_SCISSOR -> {
				// both legs opened wide, then snapped shut, crossing at the ankles
				float open = s.t() < s.windup() ? 0.75F * in : Mth.lerp(through, 0.75F, -0.3F);
				float lift = onBack ? -0.35F : 0.3F;
				f.mix(PoseBlend.RIGHT_LEG, lift, 0.0F, open, w);
				f.mix(PoseBlend.LEFT_LEG, lift, 0.0F, -open, w);
				f.mix(PoseBlend.RIGHT_ARM, onBack ? 0.25F : -1.7F, 0.0F, 0.7F, w);
				f.mix(PoseBlend.LEFT_ARM, onBack ? 0.25F : -1.7F, 0.0F, -0.7F, w);
			}
			case GroundFight.CLAW -> {
				// an arm thrown out at them, then raked back
				float reach = onBack ? -1.45F : -2.7F, raked = onBack ? -0.25F : -1.7F;
				float x = s.t() < s.windup() ? Mth.lerp(in, onBack ? -0.6F : -2.0F, reach) : Mth.lerp(through, reach, raked);
				f.mix(PoseBlend.RIGHT_ARM, x, 0.0F, 0.35F, w);
				f.mix(PoseBlend.HEAD, onBack ? 0.75F : -1.15F, 0.0F, 0.0F, w);
			}
			case GroundFight.GRAB -> {
				// both arms reaching for the legs, then pulling in
				float reach = onBack ? -1.4F : -2.75F, pulled = onBack ? -0.5F : -1.9F;
				float x = s.t() < s.windup() ? Mth.lerp(in, onBack ? -0.7F : -2.1F, reach) : Mth.lerp(through, reach, pulled);
				f.mix(PoseBlend.RIGHT_ARM, x, -0.15F, 0.2F, w);
				f.mix(PoseBlend.LEFT_ARM, x, 0.15F, -0.2F, w);
				f.mix(PoseBlend.HEAD, onBack ? 0.8F : -1.15F, 0.0F, 0.0F, w);
			}
			case GroundFight.BITE -> {
				// the head drawn back, then lunging up at the legs, the arms hauling the shoulders after it
				float head = s.t() < s.windup() ? Mth.lerp(in, onBack ? 0.5F : -0.8F, onBack ? 0.2F : -0.6F)
					: Mth.lerp(through, onBack ? 0.2F : -0.6F, onBack ? 1.25F : -1.45F);
				f.mix(PoseBlend.HEAD, head, 0.0F, 0.0F, w);
				float arms = onBack ? 0.35F : -2.2F;
				f.mix(PoseBlend.RIGHT_ARM, arms, 0.0F, 0.45F, w * through);
				f.mix(PoseBlend.LEFT_ARM, arms, 0.0F, -0.45F, w * through);
			}
			default -> {
			}
		}
	}
}
