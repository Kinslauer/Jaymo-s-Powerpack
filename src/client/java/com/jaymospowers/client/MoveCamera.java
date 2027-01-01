package com.jaymospowers.client;

import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.jaymospowers.combat.MoveView;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The move camera (Andy, 2026-12-31): in first person, a showy move of your own ({@link MoveView}) is watched from beside you, and your
 * own eyes are back as it ends. The view stands off to your right (the left where there's no room) about where you started, and turns
 * with you as you go by, so a dash is seen to cover ground. It never goes round behind where you were facing, so your keys still mean
 * the same way.
 *
 * <p>Only the view: aim, keys and field of view are as they were, and there are no bars and no slowing. A blow taken, the skip key or
 * your own change of view gives your eyes back at once. None of it in a third person view (it's seen already), with Reduced motion,
 * with Films on None, or with its own switch off ({@link #enabled}: Settings, Camera and motion). Nothing is worked out with no
 * move on but one look at {@link #start}.
 */
public final class MoveCamera {
	/** Going out from your eyes and coming back (ticks), and how far out it starts: clear of the head (share of the way). */
	private static final float OUT = 3.0F, BACK = 3.0F, CLEAR = 0.4F;
	/** Off to the side, ahead of you and up from the feet, and the height looked at (blocks, at your own size). */
	private static final double ASIDE = 3.6, AHEAD = 0.9, UP = 1.5, LOOK_UP = 1.0;
	/** How much of the ground you cover the view comes along for. */
	private static final double ALONG = 0.45;
	/** With less room than this beside you, it's left out (blocks); the most one shot lasts, and the least between two (ticks). */
	private static final double LEAST_ROOM = 1.8;
	private static final int MOST = 100, BETWEEN = 30;
	private static final String KEY = "move_camera";

	/** When this shot began (game time, -1 for none), when it ends, and when the last one did. */
	private static long start = -1L, end, last;
	private static Vec3 from = Vec3.ZERO, ahead = Vec3.ZERO;
	private static double side;
	private static int hurtBefore;

	private MoveCamera() {
	}

	public static boolean enabled() {
		return !"off".equals(ZFighterClientConfig.get(KEY, "on"));
	}

	public static void setEnabled(boolean on) {
		ZFighterClientConfig.set(KEY, on ? "on" : "off");
	}

	/** Whether it has the view now. */
	public static boolean running() {
		return start >= 0L;
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(MoveView.Shot.TYPE, (shot, context) -> begin(context.client(), shot.ticks()));
		ClientTickEvents.END_CLIENT_TICK.register(MoveCamera::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			stop(minecraft);
			last = 0L;
		});
	}

	private static void begin(Minecraft minecraft, int ticks) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return;
		}
		long now = minecraft.level.getGameTime();
		if (running()) {
			end = Math.min(start + MOST, Math.max(end, now + ticks));
			return;
		}
		if (!enabled() || !FilmPrefs.allows(true) || MotionSettings.reduced() || !minecraft.options.getCameraType().isFirstPerson()
			|| minecraft.getCameraEntity() != player || !player.isAlive() || minecraft.gui.screen() != null
			|| now >= last && now - last < BETWEEN || otherFilm()) {
			return;
		}
		from = player.position();
		ahead = Vec3.directionFromRotation(0.0F, player.getYRot());
		side = room(player, 1.0) ? 1.0 : room(player, -1.0) ? -1.0 : 0.0;
		if (side == 0.0) {
			return;
		}
		FilmPrefs.drain();
		start = now;
		end = now + Math.min(ticks, MOST);
		hurtBefore = player.hurtTime;
		minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
	}

	private static boolean otherFilm() {
		return UltimateCinematic.filming() || BeamCinematic.running() || com.jaymospowers.client.finisher.ExecutionCamera.running()
			|| com.jaymospowers.client.finisher.FinisherPose.holdsView();
	}

	private static void tick(Minecraft minecraft) {
		if (start < 0L) {
			return;
		}
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			stop(minecraft);
			return;
		}
		long now = minecraft.level.getGameTime();
		boolean struck = player.hurtTime > hurtBefore;
		hurtBefore = player.hurtTime;
		if (now >= end || now < start || struck || !player.isAlive() || FilmPrefs.skipped() || otherFilm()
			|| minecraft.getCameraEntity() != player || minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			stop(minecraft);
			last = now;
		}
	}

	private static void stop(Minecraft minecraft) {
		if (start < 0L) {
			return;
		}
		start = -1L;
		// (a view picked meanwhile is kept, and another film's is its own to give back)
		if (minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
			minecraft.options.setCameraType(CameraType.FIRST_PERSON);
		}
	}

	private static boolean room(LocalPlayer player, double to) {
		Vec3 eyes = player.getEyePosition();
		return GiantCamera.clipped(player, eyes, place(player, from, to)).distanceTo(eyes) >= LEAST_ROOM * player.getScale();
	}

	private static Vec3 place(LocalPlayer player, Vec3 feet, double to) {
		double size = player.getScale();
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		return from.lerp(feet, ALONG).add(ahead.scale(AHEAD * size)).add(right.scale(to * ASIDE * size)).add(0.0, UP * size, 0.0);
	}

	/** The view this frame, from {@code yaw} and {@code pitch} of your own: {x, y, z, yaw, pitch}, or null with no move on. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer player = minecraft.player;
		if (start < 0L || player == null || minecraft.level == null || minecraft.getCameraEntity() != player) {
			return null;
		}
		float now = minecraft.level.getGameTime() + partialTicks;
		float share = Mth.clamp(Math.min((now - start) / OUT, (end - now) / BACK), 0.0F, 1.0F);
		share = Mth.lerp(share * share * (3.0F - 2.0F * share), CLEAR, 1.0F);
		Vec3 eyes = player.getEyePosition(partialTicks), feet = player.getPosition(partialTicks);
		Vec3 at = GiantCamera.clipped(player, eyes, eyes.lerp(place(player, feet, side), share));
		Vec3 to = feet.add(0.0, LOOK_UP * player.getScale(), 0.0).subtract(at);
		double yaw = Math.toDegrees(Math.atan2(-to.x, to.z)), pitch = Math.toDegrees(-Math.atan2(to.y, to.horizontalDistance()));
		return new double[] {at.x, at.y, at.z, yaw, pitch};
	}
}
