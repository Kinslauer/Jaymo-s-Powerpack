package com.jaymoskitchen.pw.client.jump;

import com.jaymoskitchen.pw.mortal.AirCombo;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The air combo's moves on this side ({@link AirCombo}), the jump being the client's as all movement is. Vanilla+ has no
 * second jump, so these are anyone's, in their own combo (Andy's pick a1):
 * <ul>
 * <li>a fresh press of Jump in mid-air within {@link AirCombo#STEP_REACH} of a foe up in our own combo
 * ({@link AirCombo#STEPPABLE}) kicks off it ({@link AirCombo#STEP_LIFT} up, a little the way you steer) and tells the
 * server, which starts that combo again;</li>
 * <li>a press on the ground just after our launcher threw a foe is its follow-up: a spring up after it ({@link #follow});</li>
 * <li>with no such foe near, a press in mid-air over the head of one standing on the ground steps off its head, for
 * anyone ({@link #head}; the server's {@code AirCombo#groundStep});</li>
 * <li>the Dodge key in mid-air while we have a combo going ({@link AirCombo#COMBO}) is the air dash ({@link #airDash},
 * from {@code DodgeClient}; Andy's pick a3), once a spell in the air, given back by an enemy step.</li>
 * <li>while a foe of our combo hangs at the top of a throw near us ({@link AirCombo#HANG_BY}), we're held up with it
 * ({@link #hold}; Andy's pick, 2026-12-19).</li>
 * </ul>
 */
public final class EnemyStepClient {
	/** Ticks off the ground before a press counts (a jump just off the ground is a plain jump's). */
	static final int AIR_TICKS = 3;

	private static boolean wasJump, decided, dashed;
	private static int air, decidedTick = Integer.MIN_VALUE;
	/** The foe our launcher last threw ({@link AirCombo.Launched}; -1 none), and when (game time). */
	private static int launchedId = -1;
	private static long launchedAt;
	/** The height that foe's feet were thrown to and when they get there (game time), for the spring to aim at. */
	private static double launchedTopY;
	private static long launchedTopAt;
	/** The follow-up's spring, put on at the end of this tick ({@link #follow}), or null. */
	private static @Nullable Vec3 spring;

	private EnemyStepClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.player == null) {
				wasJump = false;
				dashed = false;
				air = 0;
				decidedTick = Integer.MIN_VALUE;
				launchedId = -1;
			} else {
				takes(minecraft.player);
				hold(minecraft.player);
				if (spring != null) {
					// (at the end of the tick, after the press's own jump, which would set the speed up over it)
					minecraft.player.setDeltaMovement(spring);
					minecraft.player.resetFallDistance();
					spring = null;
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(AirCombo.Launched.TYPE, (payload, context) -> {
			launchedId = payload.entityId();
			launchedAt = context.player().level().getGameTime();
			launchedTopY = payload.topY();
			launchedTopAt = payload.topAt();
		});
	}

	/**
	 * The air dash (Andy's pick a3: the Dodge key in mid-air during your own air combo): a short dash the way the movement
	 * keys point (ahead with none), held up a moment, and the server's told, which gives the combo its time again. Once a
	 * spell in the air; an enemy step gives it back. True when it went (the press is the dash's).
	 */
	public static boolean airDash(LocalPlayer player) {
		if (dashed || player.onGround() || player.isInWater() || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
			|| !Boolean.TRUE.equals(player.getAttached(AirCombo.COMBO)) || !ClientPlayNetworking.canSend(AirCombo.AirDash.TYPE)) {
			return false;
		}
		Vec3 way = steer(player);
		if (way.lengthSqr() < 1.0E-4) {
			way = Vec3.directionFromRotation(0.0F, player.getYRot());
		}
		way = way.normalize();
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(way.x * AirCombo.DASH_SPEED, Math.max(v.y, AirCombo.DASH_LIFT), way.z * AirCombo.DASH_SPEED);
		player.resetFallDistance();
		ClientPlayNetworking.send(new AirCombo.AirDash());
		dashed = true;
		return true;
	}

	/**
	 * Held up with a foe of ours hanging at the top of a throw within {@link AirCombo#HOLD_REACH}: falling no faster than
	 * {@link AirCombo#HOLD_FALL} while it hangs (set at the end of the tick, after the fall has been taken off the speed).
	 */
	private static void hold(LocalPlayer player) {
		if (player.onGround() || player.isInWater() || player.isPassenger() || player.getAbilities().flying || player.onClimbable()
			|| player.getDeltaMovement().y >= -AirCombo.HOLD_FALL) {
			return;
		}
		Integer me = player.getId();
		if (!player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AirCombo.HOLD_REACH),
			e -> e != player && e.isAlive() && me.equals(e.getAttached(AirCombo.HANG_BY))).isEmpty()) {
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x, -AirCombo.HOLD_FALL, v.z);
			player.resetFallDistance();
		}
	}

	/** The way the movement keys point, flat (length up to 1). */
	private static Vec3 steer(LocalPlayer player) {
		double yaw = Math.toRadians(player.getYRot());
		double dx = -Math.sin(yaw) * player.zza + Math.cos(yaw) * player.xxa;
		double dz = Math.cos(yaw) * player.zza + Math.sin(yaw) * player.xxa;
		double length = Math.sqrt(dx * dx + dz * dz);
		return length > 1.0 ? new Vec3(dx / length, 0.0, dz / length) : new Vec3(dx, 0.0, dz);
	}

	/**
	 * The launcher's follow-up: a fresh press of Jump on the ground within {@link AirCombo#FOLLOW_WINDOW} of our launch
	 * while that foe is still up and within {@link AirCombo#FOLLOW_REACH}: a spring up to just over it, aimed across at it,
	 * and the server's told. True when it went.
	 */
	private static boolean follow(LocalPlayer player) {
		if (launchedId < 0 || player.level().getGameTime() - launchedAt > AirCombo.FOLLOW_WINDOW
			|| !ClientPlayNetworking.canSend(AirCombo.Follow.TYPE) || !(player.level().getEntity(launchedId) instanceof LivingEntity foe)
			|| !foe.isAlive() || foe.onGround()) {
			return false;
		}
		double dx = foe.getX() - player.getX(), dz = foe.getZ() - player.getZ();
		if (dx * dx + dz * dz > AirCombo.FOLLOW_REACH * AirCombo.FOLLOW_REACH) {
			return false;
		}
		// aimed at the top of its throw, where it hangs (Andy's pick, 2026-12-19); once that's past, at where it is
		long now = player.level().getGameTime();
		double aimY = now <= launchedTopAt + AirCombo.HANG_TICKS ? Math.max(launchedTopY, foe.getY()) : foe.getY();
		double rise = aimY + AirCombo.FOLLOW_ABOVE - player.getY();
		double up = Mth.clamp(Math.sqrt(2.0 * AirCombo.GRAVITY * Math.max(rise, 0.0)), AirCombo.FOLLOW_UP_MIN, AirCombo.FOLLOW_UP_MAX);
		// across: what the air's drag leaves of a speed over the ticks to the top of the spring
		double ticks = up / AirCombo.GRAVITY;
		double carry = (1.0 - Math.pow(AirCombo.AIR_DRAG, ticks)) / (1.0 - AirCombo.AIR_DRAG);
		Vec3 across = new Vec3(dx / carry, 0.0, dz / carry);
		if (across.length() > AirCombo.FOLLOW_ACROSS) {
			across = across.normalize().scale(AirCombo.FOLLOW_ACROSS);
		}
		spring = new Vec3(across.x, up, across.z);
		ClientPlayNetworking.send(new AirCombo.Follow(launchedId));
		launchedId = -1;
		return true;
	}

	/**
	 * Whether this tick's press of Jump is an enemy step: worked out (and made) the first time anything asks in a tick,
	 * the same answer after, so it doesn't matter whose tick runs first.
	 */
	public static boolean takes(LocalPlayer player) {
		if (decidedTick == player.tickCount) {
			return decided;
		}
		decidedTick = player.tickCount;
		decided = false;
		Minecraft minecraft = Minecraft.getInstance();
		boolean jump = minecraft.options.keyJump.isDown() && minecraft.gui.screen() == null;
		boolean pressed = jump && !wasJump;
		wasJump = jump;
		// on the ground, or were the last time (the press's own jump has just lifted us): the launcher's follow-up
		if (pressed && (player.onGround() || air == 0) && !player.isInWater() && !player.isPassenger() && follow(player)) {
			air = 1;
			decided = true;
			return true;
		}
		if (player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying || player.isPassenger()
			|| player.onClimbable()) {
			air = 0;
			dashed = false;
			return false;
		}
		air++;
		if (!pressed || air < AIR_TICKS || !ClientPlayNetworking.canSend(AirCombo.Step.TYPE)) {
			return false;
		}
		LivingEntity foe = foe(player);
		if (foe == null) {
			foe = head(player);
		} else {
			// (a step off a foe in the combo gives the air dash back)
			dashed = false;
		}
		if (foe == null) {
			return false;
		}
		Vec3 way = steer(player);
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x + way.x * AirCombo.STEP_PUSH, AirCombo.STEP_LIFT, v.z + way.z * AirCombo.STEP_PUSH);
		player.resetFallDistance();
		ClientPlayNetworking.send(new AirCombo.Step(foe.getId()));
		decided = true;
		return true;
	}

	/**
	 * A body standing under {@code player}'s feet whose head they can step off (the feet between
	 * {@link AirCombo#HEAD_UNDER} under the top of its head and {@link AirCombo#HEAD_OVER} over it, over it across), the
	 * nearest, or null.
	 */
	private static @Nullable LivingEntity head(LocalPlayer player) {
		var feet = player.getBoundingBox();
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, feet.inflate(0.0, AirCombo.HEAD_OVER + 2.0, 0.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand)
				&& !player.isPassengerOfSameVehicle(e))) {
			var box = e.getBoundingBox();
			double top = box.maxY;
			if (player.getY() < top - AirCombo.HEAD_UNDER || player.getY() > top + AirCombo.HEAD_OVER
				|| feet.maxX < box.minX || feet.minX > box.maxX || feet.maxZ < box.minZ || feet.minZ > box.maxZ) {
				continue;
			}
			double d = player.getY() - top;
			if (Math.abs(d) < best) {
				best = Math.abs(d);
				nearest = e;
			}
		}
		return nearest;
	}

	/** The nearest foe within reach up in our own combo that can be stepped off, or null. */
	private static @Nullable LivingEntity foe(LocalPlayer player) {
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		int own = player.getId();
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AirCombo.STEP_REACH),
			e -> e != player && e.isAlive() && Integer.valueOf(own).equals(e.getAttached(AirCombo.STEPPABLE)))) {
			double d = e.distanceToSqr(player);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}
}
