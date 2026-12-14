package com.jaymospowers.client.freerun.moves;

import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.freerun.moves.AimGlide;
import com.jaymospowers.freerun.moves.RunMoves;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;

/**
 * The aimed glide's client side ({@link AimGlide}): falling with a bow drawn (or a spear or trident readied), the fall
 * is held to {@link AimGlide#FALL_SPEED} and the speed you had when it began fades only slowly, for up to
 * {@link AimGlide#TICKS} each time you're off the ground. Every {@link AimGlide#COST_TICKS} it asks the server, which
 * pays the feather. The momentum roll ends it ({@link #stop}); a wall hang or a held freerun move stands it aside.
 */
public final class AimGlideClient {
	/** Ticks of glide left in this run of air, and ticks into this glide (-1: not gliding). */
	private static int left = AimGlide.TICKS, gliding = -1;
	/** The flat speed the glide began with (blocks a tick). */
	private static double keep;

	private AimGlideClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(AimGlideClient::tick);
	}

	/** The local player is gliding now. */
	public static boolean gliding() {
		return gliding >= 0;
	}

	/** Ends a glide now (the air roll takes over); the rest of it waits for the next run of air. */
	public static void stop() {
		gliding = -1;
		left = 0;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable() || player.isPassenger()) {
			gliding = -1;
			left = AimGlide.TICKS;
			return;
		}
		Vec3 v = player.getDeltaMovement();
		boolean can = left > 0 && AimGlide.allowed(player) && !player.isSpectator() && !FreerunClient.active() && !FreerunClient.wallHanging()
			&& ClientPlayNetworking.canSend(RunMoves.Ask.TYPE);
		if (gliding < 0) {
			if (!can || v.y >= 0.0 || !Feathers.canSpend(player, AimGlide.COST)) {
				return;
			}
			gliding = 0;
			keep = v.horizontalDistance();
		} else if (!can || gliding % AimGlide.COST_TICKS == 0 && !Feathers.canSpend(player, AimGlide.COST)) {
			gliding = -1;
			return;
		}
		if (gliding % AimGlide.COST_TICKS == 0) {
			ClientPlayNetworking.send(new RunMoves.Ask(RunMoves.AIM_GLIDE, 0L));
		}
		gliding++;
		left--;
		keep *= AimGlide.KEEP;
		Vec3 flat = v.horizontal();
		double now = flat.length();
		Vec3 carried = now > 1.0E-3 && now < keep ? flat.scale(keep / now) : flat;
		player.setDeltaMovement(carried.x, Math.max(v.y, -AimGlide.FALL_SPEED), carried.z);
		player.resetFallDistance();
		if (gliding % 4 == 0) {
			player.level().addParticle(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), -carried.x * 0.2, 0.0, -carried.z * 0.2);
		}
	}
}
