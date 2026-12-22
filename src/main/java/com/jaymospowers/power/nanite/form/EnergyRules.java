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
 * you're on something (not up in the air). It comes from the minerals you've fed the nanites ({@link Minerals}), not
 * your food: with none left in store, it doesn't refill. It comes a little faster out in the sun ({@link #SUN}).
 *
 * Nanites fed the right things grow ({@link Upgrades}): they hold more, refill faster, scan farther, boost cheaper and
 * land cheaper. So ask this class for a player's own numbers ({@link #max}, {@link #refill}) rather than its constants.
 */
public final class EnergyRules {
	private EnergyRules() {
	}

	public static final float MAX = 100.0F;
	/** No refill for this long after spending any (ticks). */
	public static final int REFILL_DELAY = 10;
	/** At or under this, the bar shows amber and a heads-up goes out. */
	public static final float LOW = 20.0F;

	// what each power costs (per tick for the ones you stay in)
	public static final float THRUST_START = 1.0F;
	public static final float THRUST = 1.0F / 20.0F;
	public static final float THRUST_BOOST = 2.5F / 20.0F;
	/** The limb thrusters (ThrustRules): cruder, so dearer to stay up on than the real ones (about a minute on a full pool). */
	public static final float LIMBS = 1.5F / 20.0F;
	public static final float LIMBS_BOOST = 3.0F / 20.0F;
	/** A boost on the elytra inside you (see server.ElytraServer). */
	public static final float ELYTRA_BOOST = 10.0F;
	public static final float SWARM_START = 1.0F;
	public static final float SWARM = 0.5F / 20.0F;
	public static final float WALL_START = 1.0F;
	public static final float WALL = 0.25F / 20.0F;
	/** The six arms (NanoArms) held out: a trickle. */
	public static final float ARMS = 0.15F / 20.0F;
	public static final float MOB_START = 2.0F;
	public static final float MOB = 0.05F / 20.0F;
	public static final float GIANT_START = 4.0F;
	public static final float GIANT = 0.2F / 20.0F;
	public static final float TINY_START = 1.0F;
	public static final float DECOY = 8.0F;
	public static final float SCAN = 8.0F;
	public static final float GRAPPLE = 1.0F;
	public static final float SWARM_SHOT = 4.0F;
	public static final float PLATFORM_START = 1.0F;
	public static final float PLATFORM = 0.3F / 20.0F;
	public static final float BRIDGE_PER_BLOCK = 0.25F;
	/** Seeded things: lifting a mass (and a little for each block of it), and throwing it. Carrying it is free. */
	public static final float SEED_LIFT = 1.0F;
	public static final float SEED_PER_BLOCK = 0.1F;
	public static final float SEED_THROW = 1.0F;

	/** Out in the sun, the refill's extra a second. */
	public static final float SUN = 2.0F;

	/** What each Nanite Cocoon of yours still out there holds of your energy (see server.CocoonServer). */
	public static final float COCOON = 30.0F;

	/**
	 * The most energy {@code player}'s nanites hold: 100, more with Capacity fed to them (where powers cost energy), less what
	 * their cocoons hold until they're opened.
	 */
	public static float max(final Player player) {
		final java.util.List<net.minecraft.core.GlobalPos> cocoons = player.getAttached(NanoAttachments.COCOONS);
		return Upgrades.ceiling(Upgrades.level(player, Upgrades.Track.CAPACITY)) - (cocoons != null ? COCOON * cocoons.size() : 0.0F);
	}

	/** How far past the most a strike of lightning on a rod inside you overcharges you, drained in this many ticks (30 seconds). */
	public static final float OVERCHARGE = 50.0F;
	public static final int OVERCHARGE_DRAIN_TICKS = 600;

	/** The most energy there can be right now: the most, or more while overcharged. */
	public static float top(final Player player) {
		return max(player) + (NanoAttachments.overcharged(player) ? OVERCHARGE : 0.0F);
	}

	/** How much refills a tick: more with Refill fed to them, and a little more out in the sun. */
	public static float refill(final Player player) {
		return (Upgrades.refill(Upgrades.level(player, Upgrades.Track.REFILL)) + (sunny(player) ? SUN : 0.0F)) / 20.0F;
	}

	/** Out in the sun's light: the sky over your head, by day, and clear weather. */
	public static boolean sunny(final Player player) {
		final net.minecraft.world.level.Level level = player.level();
		return level.dimensionType().hasSkyLight() && level.isBrightOutside() && !level.isRaining()
			&& level.canSeeSky(net.minecraft.core.BlockPos.containing(player.getEyePosition()));
	}

	/** What the boosters cost, as a share of the usual: less with Thrust fed to them. */
	public static float boostShare(final Player player) {
		return Upgrades.boost(Upgrades.level(player, Upgrades.Track.THRUST)) / Upgrades.boost(0);
	}

	/** Energy for each point of fall damage a landing soaks up: less with Toughness fed to them. */
	public static float perDamage(final Player player) {
		return Upgrades.perDamage(Upgrades.level(player, Upgrades.Track.TOUGHNESS));
	}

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

	/** What staying in this form (and size) costs {@code player} per tick right now (0: nothing, and the pool refills). */
	public static float upkeep(final Player player, final NanoState state, final int size, final boolean boosting) {
		float upkeep = switch (state.form()) {
			case THRUST -> ThrustRules.limbs(state) ? boosting ? LIMBS_BOOST * boostShare(player) : LIMBS
				: boosting ? THRUST_BOOST * boostShare(player) : THRUST;
			case SWARM -> SWARM;
			case WALL -> WALL;
			case MOB -> MOB;
			case PLATFORM -> PLATFORM;
			case RISEN -> ARMS; // (Andy's pick r6: up on the six legs; the legs form on the ground is free)
			default -> 0.0F;
		};
		if (size == SizeRules.GIANT) {
			upkeep += GIANT;
		}
		return upkeep;
	}
}
