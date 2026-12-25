package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.form.RubberRules;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Two more Rubber-folk shapes (Andy's pick from Integrated Superheroes' rubber body, our own code; the pogo, holding Jump as
 * you land, is {@code RubberRules}' bounce). Your own client moves you, as it does for every player's motion.
 * <ul>
 * <li><b>Slingshot:</b> crouch on the ground and keep still: after {@link #DRAW} ticks you're drawn back like a band. Press
 * Jump and you're flung along your look, harder the longer you held ({@link #FULL} ticks for the most). Hold Jump as you
 * land to bounce on.</li>
 * <li><b>Parachute:</b> falling, hold Sneak and Jump together and you stretch out into a canopy: you drift down slowly
 * ({@link #CHUTE_FALL} blocks a tick at most) and steer where you look. (Jump alone still bounces you as you land.)</li>
 * </ul>
 */
public final class RubberShapesClient {
	/** Ticks crouched and still before you're drawn back, and for the strongest fling. */
	static final int DRAW = 16, FULL = 50;
	/** The fling's speed along your look (blocks a tick), least and most, and the least it sends you up. */
	static final double FLING_MIN = 1.2, FLING_MAX = 2.4, FLING_UP = 0.45;
	/** The canopy: the fastest you fall under it, how fast you start falling before it opens, and its steering. */
	static final double CHUTE_FALL = 0.16, CHUTE_OPEN = 0.3, CHUTE_STEER = 0.035, CHUTE_SPEED = 0.45;

	private static int drawn;
	private static boolean jumpWas, chuted;

	private RubberShapesClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RubberShapesClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused() || !RubberRules.rubber(player) || player.isPassenger() || player.isSpectator()
			|| player.getAbilities().flying || player.isFallFlying() || player.isInWater()) {
			drawn = 0;
			chuted = false;
			return;
		}
		boolean jump = player.input.keyPresses.jump(), sneak = player.input.keyPresses.shift();
		boolean pressed = jump && !jumpWas;
		jumpWas = jump;
		// the slingshot: crouched still on the ground, then Jump
		Vec3 v = player.getDeltaMovement();
		boolean still = v.x * v.x + v.z * v.z < 0.002;
		if (player.onGround() && sneak && still && !pressed) {
			drawn++;
			if (drawn == DRAW) {
				player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.8F, 0.6F, false);
			}
			if (drawn >= DRAW && drawn % 4 == 0) {
				player.level().addParticle(ParticleTypes.ITEM_SLIME, player.getX(), player.getY() + 0.2, player.getZ(), 0.0, 0.05, 0.0);
			}
		} else if (pressed && drawn >= DRAW && sneak) {
			float power = Mth.clamp((drawn - DRAW) / (float)(FULL - DRAW), 0.0F, 1.0F);
			double speed = Mth.lerp(power, FLING_MIN, FLING_MAX);
			Vec3 look = player.getLookAngle();
			player.setDeltaMovement(look.x * speed, Math.max(look.y * speed, FLING_UP), look.z * speed);
			player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 1.0F, 0.5F, false);
			player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 0.6F, 1.4F, false);
			drawn = 0;
			return;
		} else {
			drawn = 0;
		}
		// the parachute: Sneak and Jump held while falling
		boolean chute = !player.onGround() && jump && sneak && (chuted || v.y < -CHUTE_OPEN);
		if (chute && !chuted) {
			player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_ELYTRA.value(), SoundSource.PLAYERS, 0.9F, 0.7F, false);
		}
		chuted = chute;
		if (chute) {
			Vec3 look = player.getLookAngle();
			Vec3 flat = new Vec3(look.x, 0.0, look.z);
			flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
			double vx = v.x + flat.x * CHUTE_STEER, vz = v.z + flat.z * CHUTE_STEER;
			double h = Math.sqrt(vx * vx + vz * vz);
			if (h > CHUTE_SPEED) {
				vx *= CHUTE_SPEED / h;
				vz *= CHUTE_SPEED / h;
			}
			player.setDeltaMovement(vx, Math.max(v.y, -CHUTE_FALL), vz);
			player.resetFallDistance();
		}
	}
}
