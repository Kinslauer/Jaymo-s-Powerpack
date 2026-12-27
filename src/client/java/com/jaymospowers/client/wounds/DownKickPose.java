package com.jaymospowers.client.wounds;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.wounds.DownKick;
import com.jaymospowers.core.wounds.DownedFight;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The kick up at whoever stands over someone downed ({@link DownKick}, {@link DownedFight}), a player's or a trained
 * fighter's. On the back: the knee drawn to the chest, the foot driven out past the hips at their shins, and let down, the
 * elbows under them and the head up to see it land. On the belly: the heel drawn up behind and kicked back at them, up on
 * the forearms. A player's knee comes up in {@link DownKick#WINDUP} ticks, a fighter's slowly enough to see coming.
 */
public final class DownKickPose {
	/** A kick being drawn: ticks since the knee began to rise, ticks till the foot lands, and the leg (1 right, -1 left). */
	public record Kick(float time, float windup, int leg) {
	}

	public static final RenderStateDataKey<Kick> KEY = RenderStateDataKey.create(() -> "jaymospowers:down_kick");

	/** The leg drawn up and driven out, on the back and on the belly (radians; forward is negative). */
	static final float BACK_CHAMBER = -1.75F, BACK_OUT = -0.35F, BELLY_CHAMBER = 0.35F, BELLY_OUT = 1.05F;
	/** The foot snaps out over this long as it lands, and is held there this long (ticks). */
	static final float SNAP = 1.5F, HOLD = 2.5F;

	private DownKickPose() {
	}

	/** {@code body}'s kick this frame, or null. */
	public static @Nullable Kick of(LivingEntity body, float partialTicks) {
		if (DownedFight.act(body) != DownedFight.Act.KICK) {
			return null;
		}
		float t = body.level().getGameTime() - DownedFight.actSince(body) + partialTicks;
		float windup = body instanceof Player ? DownKick.WINDUP : DownedFight.KICK_WINDUP;
		int leg = DownKick.leg(body);
		return leg == 0 || t < 0.0F || t > windup + DownedFight.KICK_SHOWN ? null : new Kick(t, windup, leg);
	}

	/** How far the leg is from the chamber (0) to driven out (1), the foot landing at the wind-up's end. */
	static float out(Kick k) {
		return PoseBlend.smooth(Mth.clamp((k.time() - k.windup() + SNAP) / SNAP, 0.0F, 1.0F));
	}

	/** How much of the kick shows: up with the knee, back down once the foot's been held out. */
	static float weight(Kick k) {
		float rise = PoseBlend.smooth(Mth.clamp(k.time() / Math.max(1.0F, k.windup() - SNAP), 0.0F, 1.0F));
		float after = k.time() - k.windup() - HOLD;
		return rise * (1.0F - PoseBlend.smooth(Mth.clamp(after / (DownedFight.KICK_SHOWN - HOLD), 0.0F, 1.0F)));
	}

	/** Laid over however they lie. */
	public static void pose(PoseBlend.Frame f, Kick k, boolean onBack) {
		float w = weight(k), out = out(k);
		int kicking = k.leg() > 0 ? PoseBlend.RIGHT_LEG : PoseBlend.LEFT_LEG, other = k.leg() > 0 ? PoseBlend.LEFT_LEG : PoseBlend.RIGHT_LEG;
		float side = k.leg();
		if (onBack) {
			f.mix(kicking, Mth.lerp(out, BACK_CHAMBER, BACK_OUT), 0.0F, 0.05F * side, w);
			f.mix(other, -0.35F, 0.0F, -0.15F * side, w);
			f.mix(PoseBlend.HEAD, 0.85F, 0.0F, 0.0F, w);
			f.mix(PoseBlend.RIGHT_ARM, 0.3F, 0.0F, 0.4F, w);
			f.mix(PoseBlend.LEFT_ARM, 0.3F, 0.0F, -0.4F, w);
		} else {
			f.mix(kicking, Mth.lerp(out, BELLY_CHAMBER, BELLY_OUT), 0.0F, 0.12F * side, w);
			f.mix(other, 0.0F, 0.0F, -0.1F * side, w);
			f.mix(PoseBlend.HEAD, -0.7F, 0.5F * side, 0.0F, w);
			f.mix(PoseBlend.RIGHT_ARM, -2.3F, 0.0F, 0.35F, w);
			f.mix(PoseBlend.LEFT_ARM, -2.3F, 0.0F, -0.35F, w);
		}
	}
}
