package com.jaymospowers.power.nanite.form;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Rules both sides (your game and the world) must agree on, like hitbox size and gliding. */
public final class FormRules {
	private FormRules() {
	}

	private static final EntityDimensions STANDING = EntityDimensions.scalable(0.6F, 1.8F);
	private static final EntityDimensions CROUCHING = EntityDimensions.scalable(0.6F, 1.5F);

	/** The hitbox to use: the form's own box, or the game's normal one. */
	public static EntityDimensions dimensions(final Player player, final EntityDimensions original) {
		final NanoState state = NanoAttachments.get(player);
		if (state.form() == NanoForm.MOB && state.mob().isPresent()) {
			return state.mob().get().dimensions();
		}
		if (state.form() == NanoForm.SWARM) {
			return com.jaymospowers.power.nanite.unbound.Unbound.dimensions(player, state.form().dimensions()); // (The Unbound's far bigger)
		}
		final EntityDimensions custom = state.form().dimensions();
		return custom != null ? custom : original;
	}

	/**
	 * Your own game asks this before using powers. Set by the client: false when the world
	 * you're in doesn't have the mod (then only the look changes, never the movement).
	 */
	public static BooleanSupplier clientHasPowers = () -> true;

	/** Jump mid-fall without an elytra: the nanites make a glider. */
	public static boolean canNanoGlide(final Player player) {
		if (player.level().isClientSide() && !clientHasPowers.getAsBoolean()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		if (player.level().isClientSide() && !Gestures.clientGlide && !player.isFallFlying() && state.form() != NanoForm.GLIDER) {
			return false; // the glider gesture is switched off on this computer: only its key opens it (see the GLIDE request)
		}
		if (!state.feature(NanoFeatures.GLIDER) || NanoArms.legsForm(state.form()) || state.form() == NanoForm.SWARM || state.form() == NanoForm.WALL || state.form() == NanoForm.BRIDGE
			|| state.form() == NanoForm.SAY || state.form() == NanoForm.MOB || state.form() == NanoForm.PLATFORM) {
			return false;
		}
		return !player.onGround()
			&& !player.isPassenger()
			&& !player.isInWater()
			&& !player.hasEffect(MobEffects.LEVITATION)
			// Starting needs a real fall, with room under you to glide (a hop down a hill or out of a tree isn't one); once
			// gliding, keep going (the game resets fall distance to 1 while gliding). Its own key opens it anywhere in the air.
			// With an elytra inside, it opens anywhere in the air, the way a worn one does.
			&& (player.isFallFlying() || state.form() == NanoForm.GLIDER || player.fallDistance > 1.0 && airBelow(player) || !elytraInside(player).isEmpty());
	}

	/**
	 * The elytra inside your nanites, if there's one that still flies (EMPTY if not): with it, the glider flies the way
	 * an elytra does (see server.ElytraServer).
	 */
	public static ItemStack elytraInside(final LivingEntity entity) {
		if (!(entity instanceof Player player)) {
			return ItemStack.EMPTY;
		}
		final ItemStack elytra = Inside.of(player).get(InsideKind.ELYTRA);
		return elytra.isEmpty() || elytra.isDamageableItem() && elytra.nextDamageWillBreak() ? ItemStack.EMPTY : elytra;
	}

	/** Gliding on the elytra inside you, so a press of sprint can push you along (see server.ElytraServer)? */
	public static boolean elytraBoostable(final Player player) {
		if (!player.isFallFlying() || player.onGround() || hasRealGlider(player)) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && !state.chilled() && state.form() == NanoForm.GLIDER && !elytraInside(player).isEmpty();
	}

	/** How much open air (blocks) the glider needs under you to open by itself. */
	public static final double GLIDE_AIR = 3.0;

	/** Open air under the player, at least {@link #GLIDE_AIR} deep? */
	public static boolean airBelow(final Player player) {
		return player.level().noCollision(player, player.getBoundingBox().expandTowards(0.0, -GLIDE_AIR, 0.0));
	}

	/** Glider speeds (blocks per second): level flight, a steep dive, and nose up. */
	private static final double GLIDE_SPEED = 9.0;
	private static final double DIVE_SPEED = 24.0;
	private static final double SLOW_SPEED = 4.5;
	/** How fast the glider sinks (blocks per second) in the same three cases. */
	private static final double GLIDE_SINK = 2.2;
	private static final double DIVE_SINK = 14.0;
	private static final double SLOW_SINK = 0.8;
	/** How quickly the wing "catches the air": the share of the gap to the target speed closed each tick. */
	private static final double CATCH_FORWARD = 0.12;
	private static final double CATCH_FALL = 0.25;

	/**
	 * One tick of nanite-glider flight. Unlike an elytra (which turns a fall into a dive), the wing
	 * catches the air: the fall slows to a gentle sink within about half a second, and you sail forward
	 * where you look. Look down to dive faster, look up to slow down and sink less (but never climb).
	 */
	public static Vec3 glide(final LivingEntity entity, final Vec3 movement) {
		final Vec3 look = entity.getLookAngle();
		double headingX = look.x;
		double headingZ = look.z;
		double length = Math.sqrt(headingX * headingX + headingZ * headingZ);
		if (length < 1.0E-4) {
			// looking straight up or down: keep going the way you're already moving
			headingX = movement.x;
			headingZ = movement.z;
			length = Math.sqrt(headingX * headingX + headingZ * headingZ);
			if (length < 1.0E-4) {
				return movement;
			}
		}
		headingX /= length;
		headingZ /= length;
		final double dive = Mth.clamp(entity.getXRot() / 60.0, -1.0, 1.0);
		final double speed = dive >= 0.0 ? Mth.lerp(dive, GLIDE_SPEED, DIVE_SPEED) : Mth.lerp(-dive, GLIDE_SPEED, SLOW_SPEED);
		// a slight downward look costs little height; only a real dive drops you fast
		final double sink = dive >= 0.0 ? Mth.lerp(dive * dive, GLIDE_SINK, DIVE_SINK) : Mth.lerp(-dive, GLIDE_SINK, SLOW_SINK);
		return new Vec3(
			movement.x + (headingX * speed / 20.0 - movement.x) * CATCH_FORWARD,
			movement.y + (-sink / 20.0 - movement.y) * CATCH_FALL,
			movement.z + (headingZ * speed / 20.0 - movement.z) * CATCH_FORWARD
		);
	}

	/** Wearing a real glider (elytra or similar)? Then the game's own gliding wins. */
	public static boolean hasRealGlider(final LivingEntity entity) {
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			if (LivingEntity.canGlideUsing(entity.getItemBySlot(slot), slot)) {
				return true;
			}
		}
		return false;
	}

	/** Is there space to stand up (or at least crouch) where the player is? */
	public static boolean roomToStand(final Player player) {
		final AABB standing = STANDING.makeBoundingBox(player.position()).deflate(1.0E-4);
		if (player.level().noCollision(player, standing)) {
			return true;
		}
		final AABB crouching = CROUCHING.makeBoundingBox(player.position()).deflate(1.0E-4);
		return player.level().noCollision(player, crouching);
	}

	/** Is there room to stand up (not just crouch) where the player is? */
	public static boolean roomToStandUp(final Player player) {
		return player.level().noCollision(player, STANDING.makeBoundingBox(player.position()).deflate(1.0E-4));
	}

	/**
	 * Small steps aside the body can take to make room for a bigger shape (up to 0.6 blocks each way, in 0.05 steps),
	 * nearest first. Only sideways: stepping up could pop you out of a hole or onto a ledge.
	 */
	private static final double[][] STEPS = steps();

	private static double[][] steps() {
		final List<double[]> steps = new java.util.ArrayList<>();
		for (int ix = -12; ix <= 12; ix++) {
			for (int iz = -12; iz <= 12; iz++) {
				final double dx = ix * 0.05;
				final double dz = iz * 0.05;
				steps.add(new double[] {dx, 0.0, dz, dx * dx + dz * dz});
			}
		}
		steps.sort(java.util.Comparator.comparingDouble(step -> step[3]));
		return steps.toArray(new double[0][]);
	}

	/**
	 * Where the player can take on a body this size: right where they are if it fits there, or else the nearest
	 * spot a small step aside, as long as nothing is in the way of getting there (no stepping through a pane or a
	 * fence). Null if there's no such spot close by: then that shape doesn't fit here.
	 */
	public static @org.jspecify.annotations.Nullable Vec3 roomFor(final Player player, final EntityDimensions size) {
		final Vec3 here = player.position();
		final AABB now = player.getBoundingBox();
		// already stuck in something (it happens): then any way out will do
		final boolean free = player.level().noCollision(player, now.deflate(1.0E-4));
		for (double[] step : STEPS) {
			final Vec3 at = here.add(step[0], step[1], step[2]);
			if (player.level().noCollision(player, size.makeBoundingBox(at).deflate(1.0E-4))
				&& (!free || step[3] == 0.0 || player.level().noCollision(player, now.deflate(1.0E-4).expandTowards(step[0], step[1], step[2])))) {
				return at;
			}
		}
		return null;
	}

	/** Mobs ignore a disguised player they haven't noticed, and can't pick out a swarm at all. */
	public static boolean hiddenFromMobs(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.BLOCK && state.hidden() || state.form() == NanoForm.SWARM && state.feature(NanoFeatures.SWARM)
			&& !com.jaymospowers.power.nanite.unbound.Unbound.on(player); // (nobody misses The Unbound)
	}

	/** Hostile mobs close enough that can currently see this player. */
	public static List<Mob> watchingMobs(final Player player, final double range) {
		return player.level().getEntitiesOfClass(
			Mob.class,
			player.getBoundingBox().inflate(range),
			mob -> mob instanceof Enemy && mob.isAlive() && mob.hasLineOfSight(player)
		);
	}
}
