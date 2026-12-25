package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.form.GrappleHold;
import com.jaymospowers.power.nanite.form.GrappleRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The third-person view while you swing on the grapple arm, and fly on after. The game's own view jumps in front of
 * whatever comes between it and your head, and you swing low over the ground and in among trees: a ridge you'd just come over, a
 * trunk going by, and it snapped into your back and out again. So here it follows the way you came, as high as you were there
 * (over that ridge), looks past what's only in the way for a moment, and slides in, and out again, when something stays in the
 * way. It still looks where you look, and it slides back to the game's own once you've landed.
 */
public final class SwingCamera {
	private SwingCamera() {
	}

	/** The way you came: where your eyes were, a tick each, the newest at {@code newest}. */
	private static final Vec3[] CAME = new Vec3[48];
	private static int newest = -1;
	private static int kept;

	/** It goes up over what's behind you by this much at most, this fast, and down again slower (blocks, blocks a second). */
	private static final double HIGHEST = 3.0;
	private static final double UP = 14.0;
	private static final double DOWN = 5.0;
	/** Something in the way this long (seconds) and it slides in, and once it's gone out again (shares of the whole way a second). */
	private static final double PATIENCE = 0.2;
	private static final double IN = 9.0;
	private static final double OUT = 1.8;
	/** It takes over, and gives back to the game's own, over this long (seconds). */
	private static final double TAKES = 0.25;
	private static final double GIVES = 0.5;

	/** What the game was about to do with its view this frame: where your eyes are, and how far back it wanted to go. */
	private static @Nullable Vec3 eye;
	private static double wanted;

	private static double share;
	private static double raise;
	private static double back = 1.0;
	private static double blocked;
	private static long nanos;

	/** A tick's gone by: here's where your eyes are now. */
	public static void tick(final LocalPlayer player) {
		final Vec3 at = player.getEyePosition();
		if (kept > 0 && CAME[newest].distanceToSqr(at) > 36.0) {
			kept = 0; // (somewhere else altogether: teleported)
		}
		newest = (newest + 1) % CAME.length;
		CAME[newest] = at;
		kept = Math.min(kept + 1, CAME.length);
	}

	/** Before the game works out how far back its view can go. */
	public static void before(final Vec3 from, final double max) {
		eye = from;
		wanted = max;
	}

	/** Swinging, or flying on after? */
	private static boolean on(final LocalPlayer player) {
		final GrappleHold hold = GrappleRules.hold(player);
		return !player.onGround() && (hold != null && GrappleRules.releasedStart != hold.start() || GrappleRules.flying);
	}

	/** Where this view is instead of the game's own ({@code own}), looking this way; null to leave it there. */
	public static @Nullable Vec3 view(final @Nullable Entity entity, final Vec3 own, final Vec3 look) {
		final Vec3 from = eye;
		eye = null;
		final Minecraft minecraft = Minecraft.getInstance();
		if (from == null || !(entity instanceof LocalPlayer player) || player != minecraft.player || minecraft.options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK) {
			share = 0.0;
			return null;
		}
		final long now = System.nanoTime();
		final double passed = Math.clamp((now - nanos) / 1.0E9, 0.0, 0.1);
		nanos = now;
		final boolean on = on(player);
		if (share <= 0.0) {
			if (!on) {
				return null;
			}
			raise = 0.0;
			back = Math.clamp(own.distanceTo(from) / Math.max(0.1, wanted), 0.0, 1.0);
			blocked = 0.0;
		}
		share = Math.clamp(share + (on ? passed / TAKES : -passed / GIVES), 0.0, 1.0);
		// up over what's behind you, no higher than it has to be, nor than you were when you were there
		final double most = higher(from, look);
		double want = 0.0;
		for (int k = 0; most > 0.05 && k <= 4; k++) {
			final Vec3 way = look.scale(-wanted).add(0.0, most * k * 0.25, 0.0);
			if (k == 4 || SlipCamera.lookingPast(player, from, () -> free(player, from, way)) >= 0.98) {
				want = k == 0 ? 0.0 : Math.min(most, most * k * 0.25 + 0.25);
				break;
			}
		}
		raise += Math.clamp(want - raise, -DOWN * passed, UP * passed);
		final Vec3 whole = look.scale(-wanted).add(0.0, raise, 0.0);
		// and as far back as there's room, not counting what's gone again in a moment
		final double free = SlipCamera.lookingPast(player, from, () -> free(player, from, whole));
		blocked = free < 0.98 ? blocked + passed : 0.0;
		final double room = blocked > PATIENCE ? free * 0.95 : free < 0.98 ? back : 1.0;
		back += Math.clamp(room - back, -IN * passed, OUT * passed);
		// (a view set off to one side, over the shoulder, stays off to that side)
		final Vec3 off = own.subtract(from);
		final Vec3 at = from.add(whole.scale(back)).add(off.subtract(look.scale(off.dot(look))));
		final double k = share * share * (3.0 - 2.0 * share);
		return own.add(at.subtract(own).scale(k));
	}

	/** How much higher it has to be to be as high as your eyes were when you came by there. */
	private static double higher(final Vec3 from, final Vec3 look) {
		final double level = look.horizontalDistance();
		if (kept < 3 || level < 0.2) {
			return 0.0;
		}
		final double far = wanted * level;
		Vec3 was = from;
		double gone = 0.0;
		for (int k = 1; k < kept; k++) {
			final Vec3 then = CAME[Math.floorMod(newest - k, CAME.length)];
			final double step = Math.hypot(then.x - was.x, then.z - was.z);
			if (gone + step >= far && step > 1.0E-6) {
				final Vec3 at = was.add(then.subtract(was).scale((far - gone) / step));
				// (only as far as it is behind you, the way you look)
				final double dx = from.x - at.x;
				final double dz = from.z - at.z;
				final double behind = (dx * look.x + dz * look.z) / Math.max(0.1, Math.hypot(dx, dz) * level);
				return Math.clamp(at.y + 0.2 - (from.y - look.y * wanted), 0.0, HIGHEST) * Math.clamp((behind - 0.3) / 0.5, 0.0, 1.0);
			}
			gone += step;
			was = then;
		}
		return 0.0;
	}

	/** How much of the way from your eyes there's nothing in (the view has a little width of its own). */
	private static double free(final LocalPlayer player, final Vec3 from, final Vec3 whole) {
		double least = 1.0;
		final double length = whole.length();
		for (int k = 0; k < 5; k++) {
			final Vec3 off = k == 0 ? Vec3.ZERO : new Vec3((k & 1) == 0 ? 0.12 : -0.12, k < 3 ? 0.12 : -0.12, (k & 1) == 0 ? 0.12 : -0.12);
			final HitResult hit = player.level().clip(new ClipContext(from.add(off), from.add(off).add(whole), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
			if (hit.getType() != HitResult.Type.MISS) {
				least = Math.min(least, hit.getLocation().distanceTo(from.add(off)) / length);
			}
		}
		return least;
	}
}
