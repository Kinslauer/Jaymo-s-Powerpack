package com.jaymospowers.client.power.chrono;

import com.jaymospowers.client.BeamCinematic;
import com.jaymospowers.client.GiantCamera;
import com.jaymospowers.client.UltimateCinematic;
import com.jaymospowers.power.chrono.ChronoFlow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Time Flow's close camera (docs/Crowd-Fights-Plan.md, step 6b; Andy: "Last killing blow"): as a killing blow lands with no
 * other blow held off you ({@link ChronoFlow.KillShot}), the view comes in low beside you and whoever fell, the pair in
 * frame, and goes back out. Only where the view sits and points: your aim, movement and field of view are as they were.
 * It goes back at once if another blow is held on you, whose mark you need to see, or if Time Flow ends.
 */
public final class ChronoKillShot {
	/** Going in and coming back out (ticks), and how fast it lets go when it's cut short. */
	private static final float IN = 4.0F, OUT = 4.0F, CUT = 3.0F;
	/** From the middle of the pair: out to the side, back toward you, up from your feet, and the height it looks at (blocks). */
	private static final double SIDE = 1.9, BACK = 1.3, UP = 0.8, LOOK_UP = 1.0;
	/** Further out by this share of how far apart the pair are, and at most this far. */
	private static final double APART = 0.45, MOST_APART = 4.0;

	private static @Nullable Vec3 fell;
	private static float began, cut;
	/** Which side of the line from you to them the view was on as it began, kept for the shot (0: not picked yet). */
	private static int side;

	private ChronoKillShot() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ChronoFlow.KillShot.TYPE, (payload, ctx) -> {
			float now = ctx.player().level().getGameTime();
			if (fell != null && now - began >= 0.0F && now - began < ChronoFlow.KILL_SHOT_TICKS) {
				// (one blow that killed several is one shot: starting it again would snap the view back out)
				return;
			}
			if (!com.jaymospowers.client.FilmPrefs.allows(true)) {
				// the Films setting leaves it out (Andy's accessibility picks, 2026-12-19)
				return;
			}
			com.jaymospowers.client.FilmPrefs.drain();
			fell = new Vec3(payload.x(), payload.y(), payload.z());
			began = now;
			cut = Float.NaN;
			side = 0;
		});
	}

	/** Where the view goes this frame from {@code camera}, {@code yaw}, {@code pitch}: {x, y, z, yaw, pitch}; null to leave it. */
	public static double @Nullable [] view(Minecraft minecraft, Vec3 camera, float yaw, float pitch, float partialTicks) {
		LocalPlayer player = minecraft.player;
		if (fell == null) {
			return null;
		}
		float now = player == null ? 0.0F : player.level().getGameTime() + partialTicks;
		float t = now - began;
		if (player == null || t < -2.0F || t >= ChronoFlow.KILL_SHOT_TICKS || !player.isAlive() || player.position().distanceToSqr(fell) > 400.0
			|| minecraft.getCameraEntity() != player || minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK
			|| UltimateCinematic.filming() || BeamCinematic.running() || com.jaymospowers.client.FilmPrefs.skipped()) {
			fell = null;
			return null;
		}
		if (Float.isNaN(cut) && (player.getAttached(ChronoFlow.MARKS) != null || !ChronoFlow.on(player))) {
			cut = now;
		}
		float share = Mth.clamp(Math.min(t / IN, (ChronoFlow.KILL_SHOT_TICKS - t) / OUT), 0.0F, 1.0F);
		share = share * share * (3.0F - 2.0F * share);
		// Reduced motion: it cuts in and out instead of gliding (FilmPrefs#cut)
		share = com.jaymospowers.client.FilmPrefs.cut(share);
		if (!Float.isNaN(cut)) {
			share *= 1.0F - Mth.clamp((now - cut) / CUT, 0.0F, 1.0F);
		}
		if (share <= 0.0F) {
			return null;
		}
		Vec3 feet = player.getPosition(partialTicks);
		Vec3 line = new Vec3(fell.x - feet.x, 0.0, fell.z - feet.z);
		double apart = Math.min(line.length(), MOST_APART);
		Vec3 way = line.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, yaw) : line.normalize();
		Vec3 across = new Vec3(-way.z, 0.0, way.x);
		if (side == 0) {
			side = camera.subtract(feet).dot(across) < 0.0 ? -1 : 1;
		}
		double scale = player.getScale();
		Vec3 middle = feet.add(way.scale(apart * 0.5));
		double out = scale + apart * APART * 0.5;
		Vec3 want = middle.add(across.scale(side * SIDE * out)).subtract(way.scale(BACK * out)).add(0.0, UP * scale, 0.0);
		want = GiantCamera.clipped(player, player.getEyePosition(partialTicks), want);
		Vec3 at = camera.lerp(want, share);
		Vec3 to = middle.add(0.0, LOOK_UP * scale, 0.0).subtract(want);
		float wantYaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float wantPitch = (float)(-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		return new double[] {at.x, at.y, at.z, yaw + Mth.wrapDegrees(wantYaw - yaw) * share, Mth.lerp(share, pitch, wantPitch)};
	}
}
