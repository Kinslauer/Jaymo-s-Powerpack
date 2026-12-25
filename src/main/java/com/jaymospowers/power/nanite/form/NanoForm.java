package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.EntityDimensions;
import org.jspecify.annotations.Nullable;

/**
 * Every shape the nanite body can take. HUMAN is the normal player shape.
 * Each form can swap the player's hitbox for the closest upright box to its shape.
 */
public enum NanoForm {
	HUMAN(null),
	/** Copy of a full block, 1x1x1 like a real block. */
	BLOCK(EntityDimensions.fixed(0.98F, 0.98F).withEyeHeight(0.6F)),
	/** The body is the boat: flat and wide, like a vanilla boat. */
	BOAT(EntityDimensions.fixed(1.2F, 0.5625F).withEyeHeight(0.6F)),
	/** Gliding uses vanilla's flying pose and box, so no override. */
	GLIDER(null),
	/** A quick splash of cubes when landing from a big fall; normal box. */
	CUSHION(null),
	/** Squeezed into a small cube to fit through tight gaps. */
	SQUEEZE(EntityDimensions.fixed(0.45F, 0.45F).withEyeHeight(0.32F)),
	/**
	 * The legs form (Andy 2026-12-10, in place of the wall climber and the ball): your lower half is nanites, walking as your
	 * legs; normal box. Up on six legs it's {@link #RISEN}.
	 */
	LEGS(null),
	/** Retired: the ball (Andy 2026-12-10, "remove the ball"). Never entered now; kept so saved form numbers still line up. */
	BALL(null),
	/** Come apart into a flying cloud of cubes: small enough for one-block holes. */
	SWARM(EntityDimensions.fixed(0.6F, 0.6F).withEyeHeight(0.3F)),
	/** Spread flat into a shield wall standing in front of you; you stay behind it (normal box). */
	WALL(null),
	/** Stretched across a gap as a bridge you (and anyone else) can walk on (normal box). */
	BRIDGE(null),
	/** Flowed up into giant letters or a picture above you for a few seconds ({@code /nano say}); normal box. */
	SAY(null),
	/** Flying on thrusters: the normal body (in a flying pose), with jets of light from the palms and soles; normal box. */
	THRUST(null),
	/** Reeled in by the grapple arm: the normal body, one arm stretched out into a strand to the spot it grabbed; normal box. */
	GRAPPLE(null),
	/** A copy of a mob (see {@link MobCopy}): the mob's own box, which depends on the mob, so it comes from the copy. */
	MOB(null),
	/**
	 * Up on the legs form's six legs from the waist (the Octo Core's arm walk, {@link NanoArms}): walking, climbing walls and
	 * ceilings; normal box. (New forms go at the end: saves store the number.)
	 */
	RISEN(null),
	/** The building platform: your legs spread into a 3 by 3 pad of nanite blocks that stays put in the air, you on it (normal box). */
	PLATFORM(null);

	private final @Nullable EntityDimensions dimensions;

	NanoForm(final @Nullable EntityDimensions dimensions) {
		this.dimensions = dimensions;
	}

	/** The hitbox for this form, or null to keep the game's normal one. */
	public @Nullable EntityDimensions dimensions() {
		return this.dimensions;
	}

	/** The forms drawn as the normal body (every other form reshapes the body's cubes). Thrusters and the grapple keep the body's shape. */
	public boolean bodyShaped() {
		return this == HUMAN || this == THRUST || this == GRAPPLE || this == LEGS || this == RISEN;
	}

	public static NanoForm byId(final int id) {
		final NanoForm[] all = values();
		return id >= 0 && id < all.length ? all[id] : HUMAN;
	}
}
