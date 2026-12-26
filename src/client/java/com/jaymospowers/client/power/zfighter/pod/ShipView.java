package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.client.GiantCamera;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.power.zfighter.FlightClient;
import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.ShipHull;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The view while you fly a ship (Andy's picks, 2026-12-26: "both"). From the seat it leans with the ship and shakes a little
 * under boost; from behind (the game's own view key) it hangs well back, trails when the ship darts, and falls further back as
 * the boost burns. Either way boost widens it and speed draws the dust out into streaks. How much it leans and shakes is a
 * setting ({@link #percent}), down to not at all.
 */
public final class ShipView {
	static final String KEY_SWAY = "ship.sway";
	public static final int SWAY_MAX = 150;
	/** The share of the ship's lean the view takes, from the seat and from behind; the rest is seen as the cockpit (or the ship) leaning. */
	static final float LEAN = 0.45F, LEAN_BEHIND = 0.15F, LEAN_FRAME = 0.22F;
	/** How much wider the view is at full boost, for a moment as it lights, and through a jump (share of its angle). */
	static final float WIDEN = 0.13F, WIDEN_LIT = 0.10F, WIDEN_LEAP = 0.40F;
	/** The shake at full boost (degrees). */
	static final float RUMBLE = 0.22F;
	/** From behind: how far up the view hangs (blocks; how far back is the ship's own, ShipHull.back), how much further at full boost, how much it trails a change of speed (blocks for each block a tick) and at most. */
	static final double UP = 2.0, BACK_BOOST = 5.0, TRAIL = 2.2, TRAIL_MOST = 3.0;

	private static float rush, rushWas, lit, litWas, leap, leapWas;
	private static Vec3 way = Vec3.ZERO, trail = Vec3.ZERO, trailWas = Vec3.ZERO;
	private static boolean boosted;
	private static int clock;
	private static int percent = -1;

	private ShipView() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(ShipView::tick);
	}

	/** The ship you ride, while it flies, or null. */
	public static @Nullable PodEntity ship() {
		LocalPlayer player = Minecraft.getInstance().player;
		PodFlight.State state = FlightClient.state();
		return player != null && state != null && state.phase() != PodFlight.PHASE_END && player.getVehicle() instanceof PodEntity pod ? pod : null;
	}

	/** The ship you walk about in, while you're at her wheel out in deep space, or null. */
	public static @Nullable Entity wheel() {
		LocalPlayer player = Minecraft.getInstance().player;
		PodFlight.State state = FlightClient.state();
		return player != null && state != null && state.phase() == PodFlight.PHASE_SPACE && (state.flags() & PodFlight.F_DECK) == 0 && player.getVehicle() != null
			&& !(player.getVehicle() instanceof PodEntity) ? player.getVehicle() : null;
	}

	/** Whether you fly something, or stand on its deck. */
	private static @Nullable ShipHull flown() {
		PodEntity ship = ship();
		PodFlight.State state = FlightClient.state();
		return ship != null ? ship.hull() : wheel() != null || state != null && (state.flags() & PodFlight.F_DECK) != 0 ? ShipHull.WAYFARER : null;
	}

	private static void tick(Minecraft minecraft) {
		clock++;
		rushWas = rush;
		litWas = lit;
		trailWas = trail;
		ShipHull ship = flown();
		PodFlight.State state = FlightClient.state(), before = FlightClient.previous();
		if (ship == null || state == null) {
			rush = lit = leap = leapWas = 0.0F;
			trail = trailWas = way = Vec3.ZERO;
			boosted = false;
			return;
		}
		boolean climb = state.phase() == PodFlight.PHASE_CLIMB;
		double cruise = (climb ? PodFlight.CLIMB_CRUISE : PodFlight.CRUISE) * ship.cruise,
			fast = (climb ? PodFlight.CLIMB_BOOST : PodFlight.BOOST) * ship.boost;
		float want = (float) Mth.clamp((state.speed() - cruise * 1.02) / (fast - cruise), 0.0, 1.2);
		rush += (want - rush) * (want > rush ? 0.35F : 0.12F);
		boolean boost = (state.flags() & PodFlight.F_BOOST) != 0;
		lit = boost && !boosted ? 1.0F : lit * 0.82F;
		leapWas = leap;
		leap += ((state.flags() & PodFlight.F_LEAP) != 0 ? 1.0F - leap : -leap) * 0.14F;
		boosted = boost;
		// the way it goes a tick, and how far behind that the view still is
		Vec3 now = before == null ? way : new Vec3(state.x() - before.x(), state.y() - before.y(), state.z() - before.z());
		if (climb) {
			// (heard from every other tick)
			now = now.scale(0.5);
		}
		if (now.lengthSqr() > PodSpaceClient.FASTEST * PodSpaceClient.FASTEST) {
			now = way;
		}
		way = way.add(now.subtract(way).scale(0.12));
		Vec3 lag = now.subtract(way).scale(TRAIL);
		double much = lag.length();
		trail = trail.add((much > TRAIL_MOST ? lag.scale(TRAIL_MOST / much) : lag).subtract(trail).scale(0.3));
	}

	/** How much faster than cruise you go, 0 to about 1 at full boost. */
	public static float rush(float partialTicks) {
		return Mth.lerp(partialTicks, rushWas, rush);
	}

	/** How far into a jump's leap the view is, 0 to 1. */
	public static float leap(float partialTicks) {
		return Mth.lerp(partialTicks, leapWas, leap);
	}

	/** How much wider the view is than it would be (1: no wider). */
	public static float widen() {
		return 1.0F + WIDEN * Math.min(1.0F, rush) + WIDEN_LIT * lit + WIDEN_LEAP * leap;
	}

	/** Whether you see your ship from behind. */
	public static boolean behind() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK && minecraft.getCameraEntity() == minecraft.player && (ship() != null || wheel() != null);
	}

	/** Where the view goes from behind the ship, or null when it isn't there. */
	public static @Nullable Vec3 position(Minecraft minecraft, float partialTicks) {
		LocalPlayer player = minecraft.player;
		PodEntity ship = ship();
		Entity wheel = wheel();
		if (player != null && wheel != null && behind()) {
			// her whole length in view, from over her stern
			Vec3 look = player.getViewVector(partialTicks);
			double far = Math.max(ShipHull.WAYFARER.back, wheel.getBbWidth() * 0.9) + BACK_BOOST * 2.0 * Math.min(1.0F, rush(partialTicks));
			Vec3 middle = wheel.getPosition(partialTicks).add(0.0, 6.0, 0.0);
			return GiantCamera.clipped(player, middle, middle.subtract(look.scale(far)).add(player.getUpVector(partialTicks).scale(UP * 3.0)).subtract(trailWas.lerp(trail, partialTicks)));
		}
		if (player == null || ship == null || !behind()) {
			return null;
		}
		Vec3 middle = ship.getPosition(partialTicks).add(0.0, 1.2, 0.0);
		Vec3 look = player.getViewVector(partialTicks);
		double back = ship.hull().back + BACK_BOOST * Math.min(1.0F, rush(partialTicks));
		Vec3 want = middle.subtract(look.scale(back)).add(player.getUpVector(partialTicks).scale(UP)).subtract(trailWas.lerp(trail, partialTicks));
		return GiantCamera.clipped(player, middle, want);
	}

	/** How far the view is rolled (degrees, the world turned to the right when more than 0). */
	public static float roll(float partialTicks) {
		PodEntity ship = ship();
		CameraType type = Minecraft.getInstance().options.getCameraType();
		if (ship == null || type == CameraType.THIRD_PERSON_FRONT) {
			return 0.0F;
		}
		return ship.bank(partialTicks) * (type.isFirstPerson() ? LEAN : LEAN_BEHIND) * sway();
	}

	/** The left and up of the picture on the screen, for a camera whose own are {@code left} and {@code up}: turned with the lean, which the camera itself doesn't know of. */
	public static Vec3[] axes(Vec3 left, Vec3 up, float partialTicks) {
		double roll = Math.toRadians(roll(partialTicks));
		if (roll == 0.0) {
			return new Vec3[] {left, up};
		}
		double cos = Math.cos(roll), sin = Math.sin(roll);
		return new Vec3[] {left.scale(cos).subtract(up.scale(sin)), up.scale(cos).add(left.scale(sin))};
	}

	/** How far the cockpit's frame leans on the glass (degrees, its left side down when more than 0). */
	public static float frameLean(float partialTicks) {
		PodEntity ship = ship();
		return ship == null ? 0.0F : ship.bank(partialTicks) * LEAN_FRAME * sway();
	}

	/** Leans and shakes the view (with the hurt bob, so your aim never moves). */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		if (ship() == null) {
			return;
		}
		float roll = roll(partialTicks), shake = RUMBLE * Math.min(1.0F, rush(partialTicks)) * sway();
		if (shake > 0.0F) {
			float t = clock + partialTicks;
			roll += shake * Mth.sin(t * 2.3F);
			poseStack.rotateDegrees(Axis.XP, shake * 0.7F * Mth.sin(t * 3.1F + 1.0F));
		}
		if (roll != 0.0F) {
			poseStack.rotateDegrees(Axis.ZP, -roll);
		}
	}

	// ---------------------------------------------------------------- the setting

	private static float sway() {
		return MotionSettings.reduced() ? 0.0F : percent() / 100.0F;
	}

	/** How much the view leans and shakes in a ship (percent, 0: not at all). */
	public static int percent() {
		if (percent < 0) {
			try {
				percent = Math.clamp(Integer.parseInt(ZFighterClientConfig.get(KEY_SWAY, "100").trim()), 0, SWAY_MAX);
			} catch (NumberFormatException e) {
				percent = 100;
			}
		}
		return percent;
	}

	public static void setPercent(int to) {
		percent = Math.clamp(to, 0, SWAY_MAX);
		ZFighterClientConfig.set(KEY_SWAY, Integer.toString(percent));
	}
}
