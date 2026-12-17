package com.jaymospowers.client.power.web;

import com.jaymospowers.client.limbs.LimbPose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The tendrils' part in Andy's limb get-ups and idles (2026-12-16/17, {@link LimbPose}): wet, whippy, lashing out and
 * pulling. Getting up they lash out round the body, plant and haul it up; with a ground option the guard has them crossed in
 * front, a kick has them push off the ground; tumbling limp they wrap round the body like a shield; falling far they reach
 * down for the ground; sneaking still they hold the perch, arched high with the tips planted wide. All of that as the
 * walkers' jointed limbs ({@code WebTendrilLayer.bend}). Standing still they spread up and out (the spread pose, lingering
 * half a second as you move off), breathe, and fidget; a foe near or a weapon up, they rear and coil, the upper ones aimed
 * at it ({@link #rest}).
 */
final class WebTendrilLimbs {
	/** Planting for the get-up: how far out from the hips (blocks), and how far along the body they spread (blocks either way). */
	static final float HOIST_OUT = 1.05F, HOIST_ALONG = 0.8F;
	/** The perch: how far out the tips plant, and along. */
	static final float PERCH_OUT = 1.35F, PERCH_ALONG = 0.75F;
	/** A fall: how far out they reach down, and along. */
	static final float FALL_OUT = 0.9F, FALL_ALONG = 0.6F;
	/** A kick off the ground: how far out they plant. */
	static final float KICK_OUT = 0.75F;
	/** The longest a tendril reaches (blocks) for any of these. */
	static final float LONGEST = 2.3F;

	private WebTendrilLimbs() {
	}

	/**
	 * Every tendril's chord and bow ({@code WebTendrilLayer.bend}, as {@link WebTendrilWalk#legs} lays them out) for
	 * {@code frame}, from {@code roots} (model pixels), or null when nothing has them planted or wrapped.
	 */
	static float @Nullable [] legs(Player player, LimbPose.Frame frame, float[][] roots, com.jaymospowers.power.web.WebSymbioteStrain strain, float partial) {
		int mode;
		float weight;
		if (frame.hoist() > 0.0F) {
			mode = frame.option() == 2 ? GUARD : frame.option() >= 3 ? KICK : HOIST;
			weight = frame.hoist();
		} else if (frame.wrap() > 0.0F) {
			mode = WRAP;
			weight = frame.wrap();
		} else if (frame.fall() > 0.0F) {
			mode = FALL;
			weight = frame.fall();
		} else if (frame.perch() > 0.0F && !frame.ownView()) {
			mode = PERCH;
			weight = frame.perch();
		} else {
			return null;
		}
		float[] out = new float[roots.length * 6];
		Vec3 feet = player.getPosition(partial);
		for (int t = 0; t < roots.length; t++) {
			if (!WebTendrilLayer.owns(strain, t)) {
				continue;
			}
			float[] r = roots[t];
			// the body's own side (model +X is its left; the stood frame's +X its right), and where along it this one goes
			float side = r[0] >= 0.0F ? 1.0F : -1.0F;
			float stoodSide = -side;
			float along = Mth.clamp(r[1] / 8.0F, 0.0F, 1.0F) * 2.0F - 1.0F;
			Vector3f tip;
			Vector3f bow;
			switch (mode) {
				case GUARD -> {
					// crossed in front of the chest, each over to the other side
					tip = new Vector3f(-side * 2.5F, 3.0F + (t % 4) * 1.5F, -6.5F);
					bow = new Vector3f(side, -0.3F, -0.6F);
				}
				case WRAP -> {
					// wrapped round the front like a shield, crossing over
					tip = new Vector3f(-side * 2.0F, 2.0F + (t % 5) * 1.8F, -4.0F);
					bow = new Vector3f(side, -0.2F, -0.5F);
				}
				default -> {
					float outward = mode == PERCH ? PERCH_OUT : mode == FALL ? FALL_OUT : mode == KICK ? KICK_OUT : HOIST_OUT;
					float alongBy = mode == PERCH ? PERCH_ALONG : mode == FALL ? FALL_ALONG : HOIST_ALONG;
					// a little sway in each so they don't line up like posts
					float spread = 1.0F + 0.08F * Mth.sin(t * 2.1F);
					Vec3 off = frame.world(stoodSide * outward * spread, 0.0, along * alongBy);
					if (mode == FALL) {
						off = off.add(0.0, -frame.below(), 0.0);
					}
					Vec3 at = LimbPose.planted(player, feet.add(off)).subtract(feet);
					tip = frame.model(at.x, at.y, at.z);
					Vector3f up = frame.model(at.x, at.y + 1.0, at.z).sub(tip);
					// the knees arched up off the ground (high for the perch), and out
					bow = up.normalize().mul(mode == PERCH ? 1.0F : 0.7F).add(side * 0.4F, 0.0F, 0.0F);
				}
			}
			Vector3f chord = tip.sub(r[0], r[1], r[2]).div(16.0F);
			float len = chord.length();
			if (len > LONGEST) {
				chord.mul(LONGEST / len);
			}
			// reaching out from just off the back toward the spot as it lashes out
			chord.mul(Math.max(0.05F, weight));
			out[t * 6] = chord.x;
			out[t * 6 + 1] = chord.y;
			out[t * 6 + 2] = chord.z;
			out[t * 6 + 3] = bow.x;
			out[t * 6 + 4] = bow.y;
			out[t * 6 + 5] = bow.z;
		}
		return out;
	}

	private static final int HOIST = 0, GUARD = 1, KICK = 2, WRAP = 3, FALL = 4, PERCH = 5;

	/**
	 * A free tendril's rest ({@code yaw}, {@code pitch}, {@code curl}, {@code length}) moved by {@code frame}: the spread
	 * pose and its breathing, the mood (reared, coiled, the upper ones at the foe), and a fidget on one of them; on a mob
	 * with no walkers' limbs, reaching down to push it up. {@code t} the tendril, {@code upper} one of the strikers.
	 * Returns them in that order.
	 */
	static float[] rest(LimbPose.Frame frame, int t, float side, boolean upper, float yaw, float pitch, float curl, float length, float bodyRot) {
		float time = frame.time();
		if (frame.rising()) {
			// (a mob's: no walkers' limbs there) down to the ground on either side, hauling it up
			float h = frame.hoist();
			return new float[] {yaw * (1.0F + 0.3F * h), Mth.lerp(h, pitch, -1.2F), Mth.lerp(h, curl, -0.05F), length * (1.0F + 0.4F * h)};
		}
		if (frame.wrap() > 0.0F) {
			// (a mob's, limp) coiled in tight round it
			float w = frame.wrap();
			return new float[] {yaw * (1.0F - 0.4F * w), Mth.lerp(w, pitch, 0.2F), Mth.lerp(w, curl, 0.5F), length * (1.0F - 0.2F * w)};
		}
		if (frame.ownView()) {
			return new float[] {yaw, pitch, curl, length};
		}
		// the spread pose (lingering half a second as you move off): curled up and out, breathing
		float spread = Math.max(frame.idle(), frame.linger());
		if (spread > 0.0F) {
			float breathe = Mth.sin(time * 0.1F + t * 0.4F) * 0.06F;
			yaw = yaw * (1.0F + 0.35F * spread);
			pitch = pitch + (0.45F + breathe) * spread;
			curl = curl + 0.18F * spread;
		}
		// the mood: reared up and coiled, the upper ones' points on the foe
		float mood = frame.mood();
		if (mood > 0.0F) {
			pitch += 0.6F * mood;
			curl += 0.22F * mood;
			Vec3 foe = frame.foe();
			if (upper && foe != null) {
				float to = (float) (Mth.atan2(foe.z, foe.x) * Mth.RAD_TO_DEG) - 90.0F;
				float aim = Mth.wrapDegrees(to - bodyRot) * Mth.DEG_TO_RAD;
				yaw = Mth.lerp(0.55F * mood, yaw, WebTendrilLayer.aimYaw(aim, yaw));
				curl -= 0.1F * mood;
			}
		}
		// a fidget, on one of them (not with a foe about)
		if (frame.fidget() >= 0 && mood < 0.5F && frame.fidget() % 8 == t % 8) {
			float bell = Mth.sin(Mth.PI * frame.fidgetAt());
			switch ((frame.fidget() / 8) % 5) {
				// the tip curling up and uncurling
				case 0 -> curl += 0.45F * bell;
				// stroking the shoulder, or coiling down round the arm
				case 1 -> {
					yaw = Mth.lerp(bell, yaw, WebTendrilLayer.aimYaw(-side * 1.4F, yaw));
					pitch = Mth.lerp(bell, pitch, -0.35F);
					curl += 0.35F * bell;
				}
				// sniffing toward whatever's near (ahead, with nothing there)
				case 2 -> {
					float aim = 0.0F;
					Vec3 foe = frame.foe();
					if (foe != null) {
						aim = Mth.wrapDegrees((float) (Mth.atan2(foe.z, foe.x) * Mth.RAD_TO_DEG) - 90.0F - bodyRot) * Mth.DEG_TO_RAD;
					}
					yaw = Mth.lerp(bell, yaw, WebTendrilLayer.aimYaw(aim - side * 0.4F, yaw));
					pitch = Mth.lerp(bell, pitch, 0.1F + 0.05F * Mth.sin(time * 1.3F));
					curl = Mth.lerp(bell, curl, 0.05F);
					length *= 1.0F + 0.25F * bell;
				}
				// drumming on the ground
				case 3 -> {
					pitch = Mth.lerp(bell, pitch, -0.95F + 0.18F * Mth.sin(time * 1.6F));
					curl = Mth.lerp(bell, curl, 0.12F);
					length *= 1.0F + 0.3F * bell;
				}
				// snapping at nothing
				default -> {
					float snap = frame.fidgetAt() < 0.35F ? LimbPose.smooth(frame.fidgetAt() / 0.35F) : 1.0F - LimbPose.smooth((frame.fidgetAt() - 0.35F) / 0.3F);
					yaw = Mth.lerp(snap, yaw, WebTendrilLayer.aimYaw(-side * 0.35F, yaw));
					pitch = Mth.lerp(snap, pitch, 0.25F);
					curl = Mth.lerp(snap, curl, -0.08F);
					length *= 1.0F + 0.45F * snap;
				}
			}
		}
		return new float[] {yaw, pitch, curl, length};
	}
}
