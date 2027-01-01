package com.jaymospowers.power.web;

import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Riding a drake into a wall (Andy's pick, 2026-12-30), for web slingers: come down on a {@link ReefDrake}'s back and you've webbed its
 * jaws before it knows; for a while it goes where you look, fast, and it can't stop. Steer it into rock and it takes the whole of it and
 * lies stunned twice as long. Jump off (sneak) whenever you like. Left too long, it shakes you off.
 */
final class DrakeReins {
	// ---- tuning ----
	/** How long before it shakes them off (ticks), how fast it goes (blocks a tick) and how quickly it answers. */
	static final int HOLDS = 170;
	private static final double SPEED = 1.15, ANSWERS = 0.16;
	/** What hitting something does to it, a share of it by how fast it was going, and how much longer it lies there. */
	static final float WALL = 46.0F;
	static final int STUNNED = 100;
	/** How far over its back, and out to the side of it, still counts as landing on it (blocks). */
	private static final double OVER = 1.0, SIDE = 0.4;
	private static final int WEB = 0xF4F4FF;

	private DrakeReins() {
	}

	/** A web slinger coming down on {@code drake}'s back this tick, or null. */
	static @Nullable ServerPlayer lands(ServerLevel level, ReefDrake drake) {
		AABB box = drake.getBoundingBox();
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && !player.onGround() && !player.isPassenger() && !player.isShiftKeyDown() && !Downed.isDowned(player)
				&& player.getX() > box.minX - SIDE && player.getX() < box.maxX + SIDE && player.getZ() > box.minZ - SIDE && player.getZ() < box.maxZ + SIDE
				&& player.getY() > box.maxY - 0.7 && player.getY() < box.maxY + OVER && player.getKnownMovement().y < drake.getDeltaMovement().y + 0.05 && Powers.has(player, WebPower.INSTANCE)) {
				return player;
			}
		}
		return null;
	}

	/** They're on, and its jaws are webbed. */
	static boolean takes(ServerLevel level, ReefDrake drake, ServerPlayer rider) {
		if (!rider.startRiding(drake, true, true)) {
			return false;
		}
		level.playSound(null, drake.getX(), drake.getY(), drake.getZ(), SoundEvents.COBWEB_PLACE, SoundSource.PLAYERS, 1.6F, 0.8F);
		level.playSound(null, drake.getX(), drake.getY(), drake.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 1.6F, 1.7F);
		rider.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_drake.reins").withStyle(ChatFormatting.WHITE));
		return true;
	}

	/** Where it goes now, with {@code rider} steering. */
	static Vec3 steered(ReefDrake drake, ServerPlayer rider) {
		return drake.getDeltaMovement().lerp(rider.getLookAngle().scale(SPEED), ANSWERS);
	}

	/** Drawn every few ticks: a line to each side of its jaws. */
	static void lines(ServerLevel level, ReefDrake drake, ServerPlayer rider) {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, drake.getYRot()), side = new Vec3(-ahead.z, 0.0, ahead.x);
		Vec3 jaws = drake.position().add(ahead.scale(DrakeBody.JAWS_AHEAD)).add(0.0, DrakeBody.JAWS_UP, 0.0), hands = rider.position().add(0.0, 1.0, 0.0);
		MagicFx.stroke(level, hands.add(side.scale(0.35)), jaws.add(side.scale(DrakeBody.JAWS_OUT)), 0.05F, WEB);
		MagicFx.stroke(level, hands.add(side.scale(-0.35)), jaws.add(side.scale(-DrakeBody.JAWS_OUT)), 0.05F, WEB);
	}

	/** It has hit something at {@code speed}: what that does to it, and whoever's on it is thrown clear. */
	static float hits(ServerLevel level, ReefDrake drake, @Nullable ServerPlayer rider, double speed) {
		if (rider != null) {
			rider.stopRiding();
			Vec3 back = drake.getDeltaMovement().multiply(-0.5, 0.0, -0.5);
			rider.setDeltaMovement(back.x, 0.75, back.z);
			rider.syncVelocity = true;
			rider.resetFallDistance();
			rider.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 40, 0, false, false));
		}
		Vec3 at = drake.position().add(0.0, 1.0, 0.0);
		MagicFx.blast(level, at, 4.0F, ReefDrake.BLACK);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 2.2F, 0.7F);
		com.jaymospowers.core.Shakes.around(level, at, 24.0, 1.1F);
		return WALL * (float) Math.clamp(speed / SPEED, 0.3, 1.0);
	}
}
