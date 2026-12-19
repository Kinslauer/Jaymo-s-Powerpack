package com.jaymospowers.client;

import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.jaymospowers.core.Shakes;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Every power's screen shake, felt here (sent by {@link Shakes}, or started on this side). Several can run at once and
 * add up. A shake from somewhere kicks the view away from it first (a blow from the left tips your head right, a
 * landing underfoot drops it, one ahead throws it back) and then rattles; a shake from nowhere only rattles. Each
 * dies away over its own length. Applied with the hurt bob ({@code ScreenShakeMixin}), so the player's aim never moves.
 */
public final class ScreenShake {
	/** (0.20.56) Overall strength (1 = as sent), each player's own: {@code /shake <0-200>} (percent) or {@code /shake off}. */
	static final String KEY_STRENGTH = "shake.strength";
	static final int STRENGTH_MAX = 200;
	private static float intensity = 1.0F;
	/** At most this many shakes at once (the weakest gives way), and never more than this many degrees in all. */
	static final int MAX_ACTIVE = 8;
	static final float MAX_DEGREES = 7.0F;
	/** The directional kick: its share of a shake's strength, how fast it swings (radians a tick), how fast it settles. */
	static final float KICK = 1.1F, KICK_SWING = 1.3F, KICK_SETTLE = 0.35F;
	/** The rattle under it: its share for a shake from somewhere, and its speed (radians a tick). */
	static final float DIRECTED_RATTLE = 0.55F, RATTLE_SPEED = 2.6F;
	/** A shake comes on over this many ticks rather than snapping in. */
	static final float ATTACK_TICKS = 1.2F;
	/** Shakes from within this many blocks of each other (or both from nowhere) are one shake; a new one adds this share. */
	static final double SAME_SPOT = 2.0;
	static final float BUILD_UP = 0.5F;
	/** Explosions: felt this many radii away, this many degrees per block of radius (at most {@code EXPLOSION_MAX}). */
	static final double EXPLOSION_REACH = 6.0;
	static final float EXPLOSION_PER_RADIUS = 0.6F, EXPLOSION_MAX = 4.0F;
	static final int EXPLOSION_TICKS = 18;
	/** Closer than this to the camera, a shake's spot counts as under you. */
	static final double UNDERFOOT = 1.2;
	/** An explosion shakes this much harder when neither you nor it can see the sky (a cave, a cellar, a mine). */
	static final float ENCLOSED = 1.4F;
	/** A daze's slow sway (radians a tick, of its roll and its nod). */
	static final float DAZE_ROLL_SPEED = 0.11F, DAZE_NOD_SPEED = 0.07F;

	/**
	 * A heavy blow's roll (Andy's pick, 2026-12-17: "a small roll and nudge on heavy and finishing blows only"): degrees of
	 * roll with the blade across, the nod down with it, and how long it comes and goes (ticks). Not a rattle: one lean.
	 */
	static final float SWING_ROLL = 2.2F, SWING_NOD = 1.2F;
	static final int SWING_TICKS = 9;

	private static final List<Active> ACTIVE = new ArrayList<>();
	/** The heavy blow's roll under way: its side (-1 to 1) and its age (ticks; past {@link #SWING_TICKS} it's over). */
	private static float swingSide;
	private static int swingAge = SWING_TICKS;
	private static int clock;
	/** The daze after a blast beside you (BlastFx): degrees at its worst, how long it lasts, how far in it is. */
	private static float dazeDegrees;
	private static int dazeTicks, dazeAge;

	private ScreenShake() {
	}

	/** This player's own shake strength (1 = as sent, 0 = off: {@code /shake}); other view kicks follow it too. */
	public static float intensity() {
		return intensity;
	}

	private static final class Active {
		final float strength;
		final int ticks;
		final @Nullable Vec3 from;
		final float seed;
		int age;

		Active(float strength, int ticks, @Nullable Vec3 from, float seed) {
			this.strength = strength;
			this.ticks = ticks;
			this.from = from;
			this.seed = seed;
		}

		float left() {
			float t = this.age / (float)this.ticks;
			return t >= 1.0F ? 0.0F : this.strength * (1.0F - t) * (1.0F - t);
		}
	}

	/**
	 * The game's Damage Tilt slider (Options, Accessibility), 0 to 1: a blow you take shakes your view only as much as it
	 * lets the game's own hurt tilt (Andy's accessibility picks, 2026-12-19).
	 */
	public static float damageTilt() {
		return net.minecraft.client.Minecraft.getInstance().options.damageTiltStrength().get().floatValue();
	}

	static void init() {
		// (0.20.56) one from far off waits for its sound to arrive (see Blasts)
		ClientPlayNetworking.registerGlobalReceiver(Shakes.Shake.TYPE, (payload, context) -> com.jaymospowers.client.sound.Blasts.later(
			com.jaymospowers.client.sound.Blasts.shakeDelay(payload.from()), () -> add(payload.strength() * (payload.hurt() ? damageTilt() : 1.0F), payload.ticks(), payload.from())));
		ClientTickEvents.END_CLIENT_TICK.register(ScreenShake::tick);
		intensity = percent() / 100.0F;
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal("shake")
			.executes(c -> {
				c.getSource().sendFeedback(Component.translatable("message.jaymospowers.shake.now", percent()));
				return Command.SINGLE_SUCCESS;
			})
			.then(ClientCommands.literal("off").executes(c -> setPercent(c.getSource(), 0)))
			.then(ClientCommands.argument("percent", IntegerArgumentType.integer(0, STRENGTH_MAX))
				.executes(c -> setPercent(c.getSource(), IntegerArgumentType.getInteger(c, "percent"))))));
	}

	/** The player's shake strength in percent, 0 to {@link #STRENGTH_MAX} ({@code /shake}). */
	public static int percent() {
		try {
			return Math.clamp(Integer.parseInt(ZFighterClientConfig.get(KEY_STRENGTH, "100").trim()), 0, STRENGTH_MAX);
		} catch (NumberFormatException e) {
			return 100;
		}
	}

	/** Sets the shake strength in percent, as {@code /shake} does (the Settings page's choice). */
	public static void setPercent(int percent) {
		percent = Math.clamp(percent, 0, STRENGTH_MAX);
		ZFighterClientConfig.set(KEY_STRENGTH, Integer.toString(percent));
		intensity = percent / 100.0F;
	}

	private static int setPercent(FabricClientCommandSource source, int percent) {
		setPercent(percent);
		source.sendFeedback(percent == 0 ? Component.translatable("message.jaymospowers.shake.off")
			: Component.translatable("message.jaymospowers.shake.set", percent));
		return Command.SINGLE_SUCCESS;
	}

	/** A shake from nowhere in particular, {@code degrees} at its peak, over the usual length. */
	public static void add(float degrees) {
		add(degrees, Shakes.ticksFor(degrees), null);
	}

	/** A shake of {@code degrees} at its peak over {@code ticks}, kicked away from {@code from} (null: no direction). */
	public static void add(float degrees, int ticks, @Nullable Vec3 from) {
		if (degrees <= 0.02F || intensity <= 0.0F) {
			return;
		}
		ticks = Math.clamp(ticks, 1, Shakes.MAX_TICKS);
		// from the same spot as one still running (a struggle, a flurry): they build on each other as one shake
		for (int i = 0; i < ACTIVE.size(); i++) {
			Active a = ACTIVE.get(i);
			if (from == null ? a.from == null : a.from != null && a.from.distanceToSqr(from) < SAME_SPOT * SAME_SPOT) {
				ACTIVE.set(i, new Active(Math.max(degrees, a.left() + degrees * BUILD_UP), Math.max(ticks, a.ticks - a.age), from, a.seed));
				return;
			}
		}
		if (ACTIVE.size() >= MAX_ACTIVE) {
			Active weakest = ACTIVE.getFirst();
			for (Active a : ACTIVE) {
				if (a.left() < weakest.left()) {
					weakest = a;
				}
			}
			if (weakest.left() >= degrees) {
				return;
			}
			ACTIVE.remove(weakest);
		}
		ACTIVE.add(new Active(degrees, ticks, from, (clock * 7 + ACTIVE.size() * 13) % 64 * 0.37F));
	}

	/**
	 * Your heavy blow or finisher landed: the view leans with the blade ({@code side}: -1 it went to the left, 1 to the
	 * right, 0 straight down, only a nod) and settles back over {@link #SWING_TICKS}.
	 */
	public static void swingRoll(float side) {
		if (intensity <= 0.0F) {
			return;
		}
		swingSide = Math.clamp(side, -1.0F, 1.0F);
		swingAge = 0;
	}

	/** An explosion of {@code radius} went off at {@code at}: felt from there, weaker with distance. */
	public static void explosion(Vec3 at, float radius) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || radius <= 0.0F) {
			return;
		}
		double reach = radius * EXPLOSION_REACH;
		double d = minecraft.player.getEyePosition().distanceTo(at);
		if (d < reach) {
			float strength = Math.min(EXPLOSION_MAX, radius * EXPLOSION_PER_RADIUS) * (float)Math.pow(1.0 - d / reach, Shakes.FALLOFF_POWER);
			if (!minecraft.player.level().canSeeSky(BlockPos.containing(at)) && !minecraft.player.level().canSeeSky(minecraft.player.blockPosition())) {
				strength *= ENCLOSED;
			}
			add(strength, EXPLOSION_TICKS, at);
		}
	}

	/** A slow, unsteady sway of the view of {@code degrees} at first, easing off over {@code ticks} (a blast went off beside you). */
	public static void daze(float degrees, int ticks) {
		if (degrees <= 0.0F || ticks <= 0) {
			return;
		}
		float left = dazeAge < dazeTicks ? dazeDegrees * (1.0F - dazeAge / (float)dazeTicks) : 0.0F;
		if (degrees > left) {
			dazeDegrees = degrees;
			dazeTicks = ticks;
			dazeAge = 0;
		}
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			ACTIVE.clear();
			dazeAge = dazeTicks;
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		clock++;
		if (dazeAge < dazeTicks) {
			dazeAge++;
		}
		if (swingAge < SWING_TICKS) {
			swingAge++;
		}
		ACTIVE.removeIf(a -> ++a.age >= a.ticks);
	}

	/** Tips the view by every shake running (called with the hurt bob). */
	public static void apply(CameraRenderState camera, PoseStack poseStack) {
		if (ACTIVE.isEmpty() && dazeAge >= dazeTicks && swingAge >= SWING_TICKS || camera.pos == null || MotionSettings.reduced()) {
			return;
		}
		float partialTicks = camera.cameraEntityPartialTicks;
		Vec3 eye = camera.pos;
		float yawRad = camera.yRot * Mth.DEG_TO_RAD;
		// the camera's own axes on the ground: ahead, and to its left
		double fx = -Mth.sin(yawRad), fz = Mth.cos(yawRad);
		double lx = Mth.cos(yawRad), lz = Mth.sin(yawRad);
		float now = clock + partialTicks;
		float pitch = 0.0F, yaw = 0.0F, roll = 0.0F;
		for (Active a : ACTIVE) {
			float age = a.age + partialTicks;
			float t = age / a.ticks;
			if (t >= 1.0F) {
				continue;
			}
			float s = a.strength * (1.0F - t) * (1.0F - t) * Math.min(1.0F, age / ATTACK_TICKS) * intensity;
			float rattle = a.from == null ? s : s * DIRECTED_RATTLE;
			float p = now * RATTLE_SPEED + a.seed;
			pitch += rattle * (0.6F * Mth.sin(p * 1.17F) + 0.4F * Mth.sin(p * 2.03F + 1.3F));
			yaw += rattle * 0.6F * (0.6F * Mth.sin(p * 0.91F + 2.2F) + 0.4F * Mth.sin(p * 1.71F + 0.5F));
			roll += rattle * 0.8F * (0.6F * Mth.sin(p * 1.03F + 4.1F) + 0.4F * Mth.sin(p * 1.89F + 2.9F));
			if (a.from != null) {
				// where it came from, in the camera's terms: ahead, to the left, above (all -1..1)
				Vec3 d = a.from.subtract(eye);
				double ahead, left, up;
				if (d.lengthSqr() < UNDERFOOT * UNDERFOOT) {
					ahead = 0.0;
					left = 0.0;
					up = -1.0;
				} else {
					d = d.normalize();
					ahead = d.x * fx + d.z * fz;
					left = d.x * lx + d.z * lz;
					up = d.y;
				}
				// a quick swing away from it that settles back
				float kick = a.strength * KICK * intensity * (float)Math.exp(-KICK_SETTLE * age) * Mth.sin(Math.min(age * KICK_SWING, Mth.PI * 1.5F));
				pitch += kick * (float)(-ahead - up);
				roll += kick * (float)left;
				yaw += kick * 0.3F * (float)left;
			}
		}
		if (dazeAge < dazeTicks) {
			float t = (dazeAge + partialTicks) / dazeTicks;
			float s = dazeDegrees * (1.0F - t) * (1.0F - t) * intensity;
			roll += s * Mth.sin(now * DAZE_ROLL_SPEED);
			pitch += s * 0.5F * Mth.sin(now * DAZE_NOD_SPEED + 1.0F);
		}
		if (swingAge < SWING_TICKS) {
			// in quickly, out slowly: a sine over the first third, easing back over the rest
			float t = (swingAge + partialTicks) / SWING_TICKS;
			float s = (t < 0.3F ? Mth.sin(t / 0.3F * Mth.HALF_PI) : 1.0F - Mth.square((t - 0.3F) / 0.7F)) * intensity;
			s = Math.max(0.0F, s);
			roll += s * SWING_ROLL * swingSide;
			pitch += s * SWING_NOD;
		}
		float total = Math.abs(pitch) + Math.abs(yaw) + Math.abs(roll);
		float most = MAX_DEGREES * Math.max(1.0F, intensity);
		if (total > most) {
			float scale = most / total;
			pitch *= scale;
			yaw *= scale;
			roll *= scale;
		}
		if (total > 0.01F) {
			poseStack.rotateDegrees(Axis.XP, pitch);
			poseStack.rotateDegrees(Axis.YP, yaw);
			poseStack.rotateDegrees(Axis.ZP, roll);
		}
	}
}
