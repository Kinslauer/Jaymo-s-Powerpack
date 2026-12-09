package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * Nanite energy: what the powers run on in survival (in creative, or in a world whose owner switched costs off with
 * /nanoworld costs off, everything is free, the way it always was).
 *
 * One pool of 100, and most powers barely touch it. Quick powers take a small lump (a decoy, a scan, a grapple shot);
 * the ones you stay in take a little every second (thrusters most, then the swarm, the shield wall, being a giant, a
 * mob copy), and while one of those is running the pool doesn't refill. The rest are free: the glider, the ball,
 * climbing, squeezing, slipping through, disguises, the boat, the chameleon, the suit, the tools, words, a skin copy,
 * and the landing and the kinetic blast (those run on your fall and on the hits you've taken). Out of energy, whatever
 * you're in ends safely: thrusters and the swarm turn into the glider in the air.
 *
 * Refilling: fast (20 a second, so empty to full in five seconds), half a second after you last spent any, whenever
 * you're on something (not up in the air). It comes from your food, like sprinting does, but only a little: a full
 * refill costs a quarter of a food point. Hungry (6 food or less, when you can't sprint either) it refills at half the
 * speed, and starving, not at all.
 */
public final class EnergyRules {
	private EnergyRules() {
	}

	public static final float MAX = 100.0F;
	/** Refill per tick (20 a second: empty to full in five seconds). */
	public static final float REFILL = 1.0F;
	/** No refill for this long after spending any (ticks). */
	public static final int REFILL_DELAY = 10;
	/** Food exhaustion per point refilled (4 exhaustion is one food point, so a full refill is a quarter of one). */
	public static final float EXHAUSTION = 0.01F;
	/** At or under this, the bar shows amber and a heads-up goes out. */
	public static final float LOW = 20.0F;
	/** At or under this much food (when sprinting stops too), it refills at half the speed; at 0 not at all. */
	public static final int HUNGRY = 6;
	/** How much slower it refills when hungry. */
	public static final float HUNGRY_SHARE = 0.5F;

	// what each power costs (per tick for the ones you stay in)
	public static final float THRUST_START = 1.0F;
	public static final float THRUST = 1.0F / 20.0F;
	public static final float THRUST_BOOST = 2.5F / 20.0F;
	public static final float SWARM_START = 1.0F;
	public static final float SWARM = 0.5F / 20.0F;
	public static final float WALL_START = 1.0F;
	public static final float WALL = 0.25F / 20.0F;
	public static final float MOB_START = 2.0F;
	public static final float MOB = 0.05F / 20.0F;
	public static final float GIANT_START = 4.0F;
	public static final float GIANT = 0.2F / 20.0F;
	public static final float TINY_START = 1.0F;
	public static final float DECOY = 8.0F;
	public static final float SCAN = 8.0F;
	public static final float GRAPPLE = 1.0F;
	public static final float BRIDGE_PER_BLOCK = 0.25F;
	/** Seeded things: lifting a mass (and a little for each block of it), and throwing it. Carrying it is free. */
	public static final float SEED_LIFT = 1.0F;
	public static final float SEED_PER_BLOCK = 0.1F;
	public static final float SEED_THROW = 1.0F;
	/** A soft landing (and a ball's bounce, and a superhero landing): energy per point of fall damage it soaks up (1 a heart). */
	public static final float CUSHION_PER_DAMAGE = 0.5F;

	/** Do this player's powers cost energy (survival or adventure, in a world that hasn't switched costs off)? */
	public static boolean fair(final Player player) {
		return !WorldPowers.freePlay && !player.isCreative() && !player.isSpectator();
	}

	/** The energy a player has (full when costs don't apply to them). */
	public static float energy(final Player player) {
		return fair(player) ? NanoAttachments.energy(player) : MAX;
	}

	/** Can this player afford this right now (always, when costs don't apply)? */
	public static boolean affords(final Player player, final float cost) {
		return !fair(player) || NanoAttachments.energy(player) >= cost - 1.0E-3F;
	}

	/** What staying in this form (and size) costs per tick right now (0: nothing, and the pool refills). */
	public static float upkeep(final NanoState state, final int size, final boolean boosting) {
		float upkeep = switch (state.form()) {
			case THRUST -> boosting ? THRUST_BOOST : THRUST;
			case SWARM -> SWARM;
			case WALL -> WALL;
			case MOB -> MOB;
			default -> 0.0F;
		};
		if (size == SizeRules.GIANT) {
			upkeep += GIANT;
		}
		return upkeep;
	}
}
