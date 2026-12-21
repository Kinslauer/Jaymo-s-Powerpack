/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), client/handicap/HandicapMovement.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (src/main/resources/licenses/LICENSE_limb_by_limb).
 * Changed: our package; the handicaps read from Dismember's mask, cached until it changes; the crawl is ours (its pace is an
 * attribute, Crutches, so no speed cap here); the jump worked by a head and tail inject instead of a wrapped call; a cane
 * or crutch walks instead of hopping; our own movement owners (powers' flights, freerun, carrying, the downed) keep control.
 */
package com.jaymospowers.client.handicap;

import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Prosthetics;
import com.jaymospowers.core.handicap.HandicapTuning;
import com.jaymospowers.core.handicap.Handicaps;
import com.jaymospowers.core.handicap.PlayerHandicaps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The missing limbs' {@link Handicaps} applied to vanilla's movement of the local player (the client decides where its
 * player goes; the server follows). Called by {@code HandicapTravelMixin} where {@code LivingEntity.travel} starts and
 * where {@code jumpFromGround} jumps:
 * <ul>
 *   <li>one leg (Andy's pick "One leg: you hop"): the movement keys are scaled so that the hops go at
 *       {@link Handicaps#groundSpeedFactor} of the usual speed, every landing with a key held relaunches a hop, and a jump
 *       is weaker, needs a fresh press and gets no sprint boost. A Walking Cane or Crutch in hand walks instead
 *       (Crutches paces it), the jump still weak;</li>
 *   <li>no legs ("you crawl on your arms"): our own crawl (Crutches lays them down and paces it on the arms left,
 *       CrawlJumpMixin takes the jump), and no jump here either while they're not down yet;</li>
 *   <li>no limbs ("you can't move yourself"): the keys do nothing and the body turns with the camera.</li>
 * </ul>
 * Vanilla is left alone with every leg, and wherever legs do not carry the player or another mover owns them: flying (a
 * power's flight, creative, an elytra), gliding (web wings, an aercloud glider), swimming, riding, a ridden blade, Vapour
 * Form, on a ladder, levitating, carried, downed, in a freerun move (a wall run, a slide, a cling, a bar), and in an
 * alien body. A push from outside slides and stops as usual.
 */
public final class HandicapMovement {
	/** Below this length (squared) the movement keys give no direction. */
	private static final double NO_INPUT = 1.0E-7;

	/** The jump key has been held since the last one-legged jump: no other until it is pressed again. */
	private static boolean jumpHeld;
	/** A one-legged jump under way: the speed before it, put back after it but for its (weaker) rise. */
	private static boolean jumpPending;
	private static double beforeX, beforeY, beforeZ;
	/** The handicaps last read, and the masks they were read from (read again only when these change). */
	private static Handicaps seen = Handicaps.WHOLE;
	private static int seenMissing, seenFitted;
	private static boolean seenNano, seenExempt;

	private HandicapMovement() {
	}

	/** At the start of {@code travel}: what is left of the movement keys {@code input}. */
	public static Vec3 input(LivingEntity entity, Vec3 input) {
		if (!(entity instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
			return input;
		}
		jumpPending = false;
		if (!player.input.keyPresses.jump()) {
			jumpHeld = false;
		}
		Handicaps handicaps = handicaps(player);
		if (!handicaps.changesMovement() || !applies(player)) {
			return input;
		}
		if (!handicaps.canMove()) {
			player.setYBodyRot(player.getYRot());
			return Vec3.ZERO;
		}
		if (!handicaps.isHopping() || Crawl.crawling(player) || com.jaymospowers.core.wounds.Crutches.supported(player)) {
			return input;
		}
		boolean keys = input.x * input.x + input.z * input.z > NO_INPUT;
		if (keys && player.onGround()) {
			Vec3 motion = player.getDeltaMovement();
			player.setDeltaMovement(motion.x, Math.max(motion.y, HandicapTuning.HOP_VELOCITY), motion.z);
		}
		return input.scale(handicaps.groundSpeedFactor() / HandicapTuning.VANILLA_HOP_SPEED_SHARE);
	}

	/** At the head of {@code jumpFromGround}: whether the legs left refuse this jump. */
	public static boolean refusesJump(LivingEntity entity) {
		if (!(entity instanceof LocalPlayer player) || player != Minecraft.getInstance().player) {
			return false;
		}
		Handicaps handicaps = handicaps(player);
		if (!handicaps.changesMovement() || !applies(player)) {
			return false;
		}
		if (!handicaps.canJump()) {
			return true;
		}
		if (jumpHeld) {
			return true;
		}
		jumpHeld = true;
		Vec3 before = player.getDeltaMovement();
		beforeX = before.x;
		beforeY = before.y;
		beforeZ = before.z;
		jumpPending = true;
		return false;
	}

	/** At the end of {@code jumpFromGround}: the one-legged jump is weaker and gets no sprint boost. */
	public static void afterJump(LivingEntity entity) {
		if (!jumpPending || entity != Minecraft.getInstance().player) {
			return;
		}
		jumpPending = false;
		double up = entity.getDeltaMovement().y * seen.jumpFactor();
		entity.setDeltaMovement(beforeX, Math.max(beforeY, up), beforeZ);
	}

	private static boolean applies(LocalPlayer player) {
		return !player.getAbilities().flying && !player.isPassenger() && !player.isFallFlying() && !player.isSpectator()
			&& !player.isInWater() && !player.isInLava() && !player.onClimbable() && !player.hasEffect(MobEffects.LEVITATION)
			&& !com.jaymospowers.core.wounds.Downed.isDowned(player) && !com.jaymospowers.core.Carry.isCarried(player)
			&& !com.jaymospowers.client.FlightRolls.flying(player) && !com.jaymospowers.client.power.smoke.SmokeFlightClient.flying()
			&& !com.jaymospowers.power.arsenal.ArsenalRide.riding(player)
			&& player.getAttached(com.jaymospowers.power.web.WebPower.WINGS) == null
			&& !(player.isUsingItem() && player.getUseItem().getItem() instanceof com.jaymospowers.aether.gear.AercloudGliderItem)
			&& com.jaymospowers.client.freerun.FreerunClient.move() == com.jaymospowers.freerun.Freerun.NONE;
	}

	/** The local player's handicaps, read again only when what they come from has changed (no allocation otherwise). */
	private static Handicaps handicaps(LocalPlayer player) {
		int missing = Dismember.missing(player);
		if (missing == 0) {
			seenMissing = 0;
			seen = Handicaps.WHOLE;
			return seen;
		}
		int fitted = Prosthetics.fitted(player);
		boolean nano = com.jaymospowers.power.nanite.form.NanoArms.legs(player);
		boolean exempt = player.isCreative() || com.jaymospowers.power.xenoform.XenoformState.transformed(player);
		if (missing != seenMissing || fitted != seenFitted || nano != seenNano || exempt != seenExempt) {
			seenMissing = missing;
			seenFitted = fitted;
			seenNano = nano;
			seenExempt = exempt;
			seen = PlayerHandicaps.of(player);
		}
		return seen;
	}
}
