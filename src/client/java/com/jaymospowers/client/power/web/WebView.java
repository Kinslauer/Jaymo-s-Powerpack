package com.jaymospowers.client.power.web;

import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.web.WebParkour;
import com.jaymospowers.power.web.WebPose;
import com.jaymospowers.power.web.WebPower;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A web slinger's own view follows the body, each part with its own switch in Settings:
 * <ul>
 * <li><b>Lean:</b> in first person the view leans a few degrees toward the web that's carrying you, more the harder it
 * pulls you round.</li>
 * <li><b>Turned over:</b> crawling along a ceiling or hanging head down, the view turns over with you, and the mouse and
 * strafe keys with it ({@link com.jaymospowers.client.TurnedView}).</li>
 * <li><b>Flips:</b> in first person a flip off a web takes the view once round, quickly, and sets it down where you were
 * aiming. The aim itself never moves.</li>
 * </ul>
 * Reduced motion turns all three off.
 */
public final class WebView {
	/** The most the view leans in a swing (degrees), and how quickly it eases there and back (share of the way, a tick). */
	static final float LEAN = 6.0F, LEAN_EASE = 0.16F;
	/** The lean is all there at this speed (blocks/tick). */
	static final double LEAN_SPEED = 0.9;
	/** Ticks to turn right over, and how far (blocks) the eyes drop crawling flat under a ceiling. */
	static final float TURN_TICKS = 7.0F;
	public static final double CRAWL_DROP = 0.35;
	/** The view's turn is done in this share of the flip: the last of it is flown looking ahead again. */
	static final float FLIP_SHARE = 0.7F;
	/** The switches, in {@code config/jaymospowers-client.properties}. */
	static final String LEAN_OFF = "web.view_lean.off", OVER_OFF = "web.view_over.off", FLIPS_OFF = "web.view_flips.off";

	private static float lean, lastLean;
	private static float over, lastOver;

	private WebView() {
	}

	public static boolean leans() {
		return on(LEAN_OFF);
	}

	public static void setLeans(boolean on) {
		set(LEAN_OFF, on);
	}

	public static boolean turnsOver() {
		return on(OVER_OFF);
	}

	public static void setTurnsOver(boolean on) {
		set(OVER_OFF, on);
	}

	public static boolean flips() {
		return on(FLIPS_OFF);
	}

	public static void setFlips(boolean on) {
		set(FLIPS_OFF, on);
	}

	private static boolean on(String key) {
		return !"true".equals(ZFighterClientConfig.get(key, "false"));
	}

	private static void set(String key, boolean on) {
		ZFighterClientConfig.set(key, on ? "false" : "true");
	}

	/** Every client tick, whoever you are: a view that was turned eases back when the power, the web or the ceiling goes. */
	static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			lean = lastLean = over = lastOver = 0.0F;
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		lastLean = lean;
		lean += (leanTo(player) - lean) * LEAN_EASE;
		if (Math.abs(lean) < 0.01F) {
			lean = 0.0F;
		}
		lastOver = over;
		boolean turned = player.isAlive() && (crawling(player) || player.getAttached(WebPower.UPSIDE) != null) && turnsOver() && !MotionSettings.reduced();
		over = Mth.clamp(over + (turned ? 1.0F : -1.0F) / TURN_TICKS, 0.0F, 1.0F);
	}

	/** Where the lean is heading (degrees, + to the right): toward whatever web is carrying you, by how far to the side it is. */
	private static float leanTo(LocalPlayer player) {
		WebSwing swing = WebPowerClient.INSTANCE.swing;
		if (!swing.attached() || player.onGround() || player.isPassenger() || !leans() || MotionSettings.reduced()) {
			return 0.0F;
		}
		Vec3 pull = swing.pulling(player);
		double speed = player.getDeltaMovement().length();
		if (pull == null || speed < 0.1) {
			return 0.0F;
		}
		// your right is (-cos yaw, -sin yaw)
		double yaw = Math.toRadians(player.getYRot());
		double side = -pull.x * Math.cos(yaw) - pull.z * Math.sin(yaw);
		return (float)(LEAN * Mth.clamp(side * 1.6, -1.0, 1.0) * Math.min(1.0, speed / LEAN_SPEED));
	}

	/** Whether {@code entity} is a web slinger flat against a ceiling. */
	public static boolean crawling(@Nullable Entity entity) {
		Integer move = entity == null ? null : entity.getAttached(WebParkour.MOVE);
		return move != null && WebParkour.kind(move) == WebParkour.CLING && WebParkour.face(move) == Direction.UP.get3DDataValue();
	}

	/** How far over your own view is turned (0 to 1, smoothed); 0 for anyone else's. */
	public static float over(@Nullable Entity entity, float partialTicks) {
		if (entity == null || entity != Minecraft.getInstance().player || over == 0.0F && lastOver == 0.0F) {
			return 0.0F;
		}
		return smooth(Mth.lerp(partialTicks, lastOver, over));
	}

	private static float smooth(float x) {
		return x * x * (3.0F - 2.0F * x);
	}

	/** First person, with the other view turns ({@code ScreenShakeMixin}): the lean, and a flip's one turn. */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !minecraft.options.getCameraType().isFirstPerson()) {
			return;
		}
		float roll = Mth.lerp(partialTicks, lastLean, lean);
		if (roll != 0.0F) {
			// (a turn about +Z leans the top of the view to the right)
			poseStack.rotateDegrees(Axis.ZP, roll);
		}
		WebPose pose = player.getAttached(WebPower.POSE);
		if (pose == null || !flips() || MotionSettings.reduced() || !Powers.has(player, WebPower.INSTANCE)) {
			return;
		}
		float p = pose.progress(player.level().getGameTime() + partialTicks) / FLIP_SHARE;
		if (p <= 0.0F || p >= 1.0F) {
			return;
		}
		float turn = 360.0F * smooth(p);
		switch (pose.kind()) {
			case WebPose.FRONT_FLIP, WebPose.PIKE_FLIP, WebPose.HANDSPRING, WebPose.DOUBLE_FRONT -> poseStack.rotateDegrees(Axis.XP, turn);
			case WebPose.BACK_FLIP, WebPose.TWIST_FLIP, WebPose.STAND_BACKFLIP, WebPose.LAYOUT_TWIST, WebPose.DOUBLE_BACK ->
				poseStack.rotateDegrees(Axis.XP, -turn);
			// over sideways: the body's top goes to its left for a side of 1
			case WebPose.CARTWHEEL, WebPose.SIDE_ROLL, WebPose.SIDE_FLIP -> poseStack.rotateDegrees(Axis.ZP, -Math.signum(pose.side()) * turn);
			// laid out ahead and twisting about its own length
			case WebPose.CORKSCREW -> poseStack.rotateDegrees(Axis.ZP, Math.signum(pose.side()) * turn);
			default -> {
			}
		}
	}
}
