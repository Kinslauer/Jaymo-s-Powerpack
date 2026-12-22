package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What nanites grow when they're fed (Nanotech Body's upgrades; Andy's picks u1 and u2): five tracks of three levels, each
 * fed a material from deeper in the game, by hand (crouch + the suit key holding it, or from the wheel's Growth page) or at
 * a Nanite Chamber. They belong to the nanites ({@link NanoAttachments#UPGRADES}, kept through death, and carried on the
 * Nanites item while they're out of you; a new swarm starts with none), and count only where powers cost energy: in creative
 * nothing changes.
 * <p>Packed into one int, two bits a track (0 to 3), and above them, from bit 16, a bit a track for level IV, which only a
 * Swarm Heart gives (from III): what's left of a nanite nest's heart frozen to death.
 */
public final class Upgrades {
	private Upgrades() {
	}

	/** The most a track's own food takes it to. */
	public static final int MOST = 3;
	/** The most of all: IV, from a Swarm Heart. */
	public static final int TOP = 4;
	private static final int IV_BITS = 16;

	public enum Track {
		/** More energy: the ceiling 125, 150, 175 (from 100), and 200 at IV. */
		CAPACITY("capacity", Items.DIAMOND, 2, 4, 8),
		/** Faster refill: 24, 28, 32 energy a second (from 20). */
		REFILL("refill", Items.GOLD_BLOCK, 1, 2, 4),
		/** A farther scan: ores 20, 24, 28 blocks, rare ores 10, 12, 14, creatures 28, 32, 36 (from 16, 8 and 24). */
		SCAN("scan", Items.AMETHYST_SHARD, 8, 16, 32),
		/** A cheaper boost on thrusters: 2.2, 1.9, 1.6 a second (from 2.5). */
		THRUST("thrust", Items.BLAZE_ROD, 4, 8, 16),
		/** Tougher cubes: landings cost 0.4, 0.3, 0.25 per point of damage (from 0.5). */
		TOUGHNESS("toughness", Items.NETHERITE_SCRAP, 1, 2, 4);

		public final String id;
		public final Item food;
		private final int[] costs;

		Track(final String id, final Item food, final int... costs) {
			this.id = id;
			this.food = food;
			this.costs = costs;
		}

		/** What the next level costs, from this one (0 to 2): how many of its food. */
		public int cost(final int from) {
			return this.costs[Math.max(0, Math.min(MOST - 1, from))];
		}

		/** What the next level eats, from this one: its food to III, then a Swarm Heart; null at IV. */
		public @Nullable Item nextFood(final int from) {
			return from < MOST ? this.food : from == MOST ? NanoItems.SWARM_HEART : null;
		}

		/** How many of nextFood the next level takes (0 at IV). */
		public int nextCost(final int from) {
			return from < MOST ? this.cost(from) : from == MOST ? 1 : 0;
		}

		public static @Nullable Track byId(final String id) {
			for (Track track : values()) {
				if (track.id.equals(id)) {
					return track;
				}
			}
			return null;
		}
	}

	/** The track this is food for (null: none). */
	public static @Nullable Track feeds(final ItemStack stack) {
		for (Track track : Track.values()) {
			if (stack.is(track.food)) {
				return track;
			}
		}
		return null;
	}

	/** Does a swarm eat this to grow (a track's food, or a Swarm Heart)? */
	public static boolean food(final ItemStack stack) {
		return stack.is(NanoItems.SWARM_HEART) || feeds(stack) != null;
	}

	public static int level(final int packed, final Track track) {
		return (packed >> (IV_BITS + track.ordinal()) & 1) != 0 ? TOP : packed >> (track.ordinal() * 2) & 3;
	}

	public static int with(final int packed, final Track track, final int level) {
		final int shift = track.ordinal() * 2;
		final int iv = 1 << (IV_BITS + track.ordinal());
		final int low = (packed & ~(3 << shift)) | (Math.max(0, Math.min(MOST, level)) << shift);
		return level >= TOP ? low | iv : low & ~iv;
	}

	/** The levels as fed (whatever the game mode). */
	public static int of(final Player player) {
		final Integer packed = player.getAttached(NanoAttachments.UPGRADES);
		return packed != null ? packed : 0;
	}

	/** A track's level as it counts right now (0 where powers are free). */
	public static int level(final Player player, final Track track) {
		final int packed = of(player);
		return packed != 0 && EnergyRules.fair(player) ? level(packed, track) : 0;
	}

	/** How many levels in all (0 to 20). */
	public static int total(final int packed) {
		int total = 0;
		for (Track track : Track.values()) {
			total += level(packed, track);
		}
		return total;
	}

	// ---- what each level does

	public static float ceiling(final int capacity) {
		return EnergyRules.MAX + 25.0F * capacity;
	}

	/** Refill a second. */
	public static float refill(final int level) {
		return 20.0F + 4.0F * level;
	}

	public static float scanOres(final int level) {
		return 16.0F + 4.0F * level;
	}

	public static float scanRareOres(final int level) {
		return 8.0F + 2.0F * level;
	}

	public static float scanCreatures(final int level) {
		return 24.0F + 4.0F * level;
	}

	/** The thrusters' boost, a second. */
	public static float boost(final int level) {
		return 2.5F - 0.3F * level;
	}

	/** Energy per point of damage a landing soaks up. */
	public static float perDamage(final int level) {
		return switch (level) {
			case 1 -> 0.4F;
			case 2 -> 0.3F;
			case 3 -> 0.25F;
			case 4 -> 0.2F;
			default -> 0.5F;
		};
	}
}
