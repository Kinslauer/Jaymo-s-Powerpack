package com.jaymoskitchen.client.climate;

import com.jaymoskitchen.climate.Shivering;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Shivering on your own screen ({@link Shivering}; Andy's picks, 2026-12-08): the field of view twitches in short bursts,
 * three to five tiny quick in-and-out twitches, then a pause of one to three seconds, bigger and more often the colder
 * you are; and while a burst runs the camera trembles a little side to side. A hard shiver also keeps a faint tremble
 * between bursts. The twitch follows the game's FOV Effects slider and the tremble its Distortion Effects slider, so
 * either can be turned down or off; Reduced motion stops both, and the screen shake strength scales the tremble
 * ({@link com.jaymoskitchen.client.MotionPrefs}). The field of view goes through {@code ShiverFovMixin}, the tremble through
 * {@code ShiverCameraMixin}.
 */
public final class ShiverView {
	/** How far a twitch narrows the view at its deepest (share of the field of view): light and hard shivers. */
	static final float LIGHT_TWITCH = 0.015F, HARD_TWITCH = 0.035F;
	/** Ticks a twitch takes (in and back out). */
	static final int TWITCH_TICKS = 3;
	/** Twitches in a burst: light, hard (each up to this many more at random). */
	static final int LIGHT_TWITCHES = 3, HARD_TWITCHES = 4, MORE_TWITCHES = 1;
	/** Ticks between bursts: light 40-60, hard 20-40. */
	static final int LIGHT_PAUSE = 40, HARD_PAUSE = 20, PAUSE_SPREAD = 20;
	/** The camera's tremble side to side (degrees): during a burst light and hard, and between bursts in a hard shiver. */
	static final float LIGHT_TREMBLE = 0.25F, HARD_TREMBLE = 0.6F, HARD_IDLE_TREMBLE = 0.12F;
	/** How fast the tremble shakes (radians a tick). */
	static final float TREMBLE_RATE = 2.6F;
	/** How fast the shiver's strength follows the cold (share a tick), so it eases in and out. */
	static final float EASE = 0.08F;

	private static final RandomSource RANDOM = RandomSource.create();
	/** The shiver's eased strength: 0 none, 1 light, 2 hard. */
	private static float strength, lastStrength;
	/** Ticks left in the pause before the next burst; twitches left in this burst and ticks into the current twitch. */
	private static int pause = LIGHT_PAUSE, twitchesLeft, twitchTick;

	private ShiverView() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client));
	}

	private static void tick(Minecraft client) {
		lastStrength = strength;
		int shiver = client.player == null || client.isPaused() ? Shivering.NONE : Shivering.of(client.player);
		strength += (shiver - strength) * EASE;
		if (shiver == Shivering.NONE && strength < 0.02F) {
			strength = 0.0F;
			twitchesLeft = 0;
			return;
		}
		if (twitchesLeft > 0) {
			if (++twitchTick >= TWITCH_TICKS) {
				twitchTick = 0;
				twitchesLeft--;
				if (twitchesLeft == 0) {
					boolean hard = shiver == Shivering.HARD;
					pause = (hard ? HARD_PAUSE : LIGHT_PAUSE) + RANDOM.nextInt(PAUSE_SPREAD + 1);
				}
			}
		} else if (shiver != Shivering.NONE && --pause <= 0) {
			boolean hard = shiver == Shivering.HARD;
			twitchesLeft = (hard ? HARD_TWITCHES : LIGHT_TWITCHES) + RANDOM.nextInt(MORE_TWITCHES + 1);
			twitchTick = 0;
		}
	}

	/** The eased strength now: 0 none to 2 hard. */
	private static float strength(float partialTicks) {
		return Mth.lerp(partialTicks, lastStrength, strength);
	}

	/** Where in its twitch the view is: 0 at rest, up to 1 at the deepest; 0 between bursts. */
	private static float twitch(float partialTicks) {
		if (twitchesLeft <= 0) {
			return 0.0F;
		}
		float t = Mth.clamp((twitchTick + partialTicks) / TWITCH_TICKS, 0.0F, 1.0F);
		return Mth.sin(t * Mth.PI);
	}

	/** The field of view {@code fov}, narrowed by the twitch. */
	public static float fov(float fov, float partialTicks) {
		float s = strength(partialTicks);
		if (s <= 0.0F || com.jaymoskitchen.client.MotionPrefs.reduced()) {
			return fov;
		}
		float depth = s <= 1.0F ? LIGHT_TWITCH * s : Mth.lerp(s - 1.0F, LIGHT_TWITCH, HARD_TWITCH);
		float scale = Minecraft.getInstance().options.fovEffectScale().get().floatValue();
		return fov * (1.0F - depth * twitch(partialTicks) * scale);
	}

	/** The camera's tremble side to side, on the view's pose. */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		float s = strength(partialTicks);
		Minecraft minecraft = Minecraft.getInstance();
		if (s <= 0.0F || minecraft.player == null) {
			return;
		}
		boolean bursting = twitchesLeft > 0;
		float amount = bursting ? (s <= 1.0F ? LIGHT_TREMBLE * s : Mth.lerp(s - 1.0F, LIGHT_TREMBLE, HARD_TREMBLE))
			: Math.max(0.0F, s - 1.0F) * HARD_IDLE_TREMBLE;
		// Distortion Effects, Reduced motion and the shake strength all scale it (Andy's accessibility picks, 2026-12-19)
		amount *= minecraft.options.screenEffectScale().get().floatValue() * com.jaymoskitchen.client.MotionPrefs.shake();
		if (amount <= 0.0F) {
			return;
		}
		float time = minecraft.player.tickCount + partialTicks;
		// two shakes out of step, so it never settles into an even wobble
		float yaw = (Mth.sin(time * TREMBLE_RATE) * 0.7F + Mth.sin(time * TREMBLE_RATE * 1.7F + 1.3F) * 0.3F) * amount;
		poseStack.rotateDegrees(Axis.YP, yaw);
	}
}
