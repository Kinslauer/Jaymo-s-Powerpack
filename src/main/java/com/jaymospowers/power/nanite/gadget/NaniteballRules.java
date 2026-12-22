package com.jaymospowers.power.nanite.gadget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Naniteball: a ball of eating nanites, thrown like a snowball. What it hits, the nanites eat at: a creature or a
 * player gets a coat of them that bites for a couple of seconds, and a block is slowly eaten away (it dissolves the way a
 * Nanite Digger's blocks do). It flies through water as if the water weren't there, and in water it hits harder: the
 * water carries the nanites to every creature in it nearby, and a block it hits takes the blocks around it with it.
 * Fire burns the nanites off a creature over about a second (they fly off as embers); lava burns them up at once.
 */
public final class NaniteballRules {
	private NaniteballRules() {
	}

	/** How long the nanites eat at a creature they coat (ticks). Hitting it again starts this over (it doesn't add up). */
	public static final int COAT_TICKS = 40;
	/** They bite this often (ticks): one bite as they land, then one each time this comes round (half a second: a creature can't be hurt again sooner). */
	public static final int BITE_EVERY = 10;
	/** ...this much each time (half a heart). */
	public static final float BITE_DAMAGE = 1.0F;
	/** Fire catching a coat burns it off over this long (ticks): it still bites until it's gone. Lava takes it at once. */
	public static final int BURN_TICKS = 20;
	/** In water, a hit spreads through the water to the creatures in it this near (blocks). */
	public static final double SPREAD = 4.5;
	/** How long the nanites take to eat a block (ticks): this much, ... */
	public static final int EAT_BASE = 30;
	/** ...this much more for each point of its hardness (stone is 1.5, dirt 0.5, deepslate 3), ... */
	public static final int EAT_PER_HARDNESS = 25;
	/** ...but never longer than this. (Blocks an iron pickaxe can't take, and unbreakable ones, aren't eaten at all.) */
	public static final int EAT_MOST = 200;
	/** In water, the blocks around the one it hits that go too: left, right, in front, behind and under. */
	public static final Direction[] UNDERWATER_TOO = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};

	/** How long the nanites take to eat a block this hard. */
	public static int eatTicks(final float hardness) {
		return Math.min(EAT_MOST, EAT_BASE + Math.round(Math.max(0.0F, hardness) * EAT_PER_HARDNESS));
	}

	/** Does a bite land on this tick of a coat (counted from when it landed: 0, 10, 20, ...)? */
	public static boolean bites(final int age) {
		return age % BITE_EVERY == 0 && age <= COAT_TICKS;
	}

	/** The blocks a hit on this block eats: that one, and in water the ones around it too. */
	public static BlockPos[] eaten(final BlockPos hit, final boolean underwater) {
		if (!underwater) {
			return new BlockPos[] {hit};
		}
		final BlockPos[] all = new BlockPos[1 + UNDERWATER_TOO.length];
		all[0] = hit;
		for (int i = 0; i < UNDERWATER_TOO.length; i++) {
			all[i + 1] = hit.relative(UNDERWATER_TOO[i]);
		}
		return all;
	}

	/**
	 * Do the nanites eat at this (thrown by {@code by}, or by nothing, from a dispenser)? Creatures and players, but not
	 * whoever threw it, their own pets, armor stands, or players in creative or that the server keeps them from hurting.
	 */
	public static boolean coats(final Entity entity, final @Nullable Entity by) {
		if (!(entity instanceof LivingEntity living) || entity == by || !living.isAlive() || living.isRemoved() || living.isSpectator()
			|| entity instanceof ArmorStand) {
			return false;
		}
		if (by != null && entity instanceof OwnableEntity pet) {
			final EntityReference<LivingEntity> owner = pet.getOwnerReference();
			if (owner != null && owner.getUUID().equals(by.getUUID())) {
				return false;
			}
		}
		if (entity instanceof Player other) {
			return !other.isCreative() && (!(by instanceof Player thrower) || thrower.canHarmPlayer(other));
		}
		return true;
	}
}
