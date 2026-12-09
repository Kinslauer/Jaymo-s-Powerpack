package com.jaymospowers.power.nanite.form;

import com.jaymospowers.core.wounds.Downed;
import net.minecraft.server.level.ServerPlayer;

/**
 * A nanite body downed (Andy's nanite pick F7): it still goes down like everyone, but its cubes pour it along the ground
 * faster than any downed body crawls, and pull back together while it lies there, slowly closing its hurts and growing
 * back lost limbs. Standing up takes twice as long, the body gathering itself first. Downed's own rules call these.
 */
public final class SwarmDown {
	/** The crawl's slow (as Downed's, a multiplier off walking): quicker than even the first rush of adrenaline. */
	public static final double CRAWL_SLOW = -0.15;
	/** How often the cubes close a hurt (ticks), and by how much (health); and how often a lost limb grows back. */
	static final int MEND_EVERY = 60, LIMB_EVERY = 600;
	static final float MEND = 1.0F;
	/** The rise takes this many times as long. */
	public static final int RISE_TIMES = 2;

	private SwarmDown() {
	}

	/** Nanites through this body. */
	public static boolean swarm(final ServerPlayer player) {
		return NanoAttachments.get(player).absorbed();
	}

	/** The downed crawl's slow for {@code player}: the swarm's, unless passed out (then it lies as anyone does). */
	public static double crawlSlow(final ServerPlayer player, final double slow, final boolean passedOut) {
		return !passedOut && swarm(player) ? CRAWL_SLOW : slow;
	}

	/** How long {@code player}'s rise takes, from what it would. */
	public static int riseLength(final ServerPlayer player, final int length) {
		return swarm(player) ? length * RISE_TIMES : length;
	}

	/** Each tick a nanite body lies downed (and not passed out): the slow mending. */
	public static void mend(final ServerPlayer player, final long now) {
		if (!swarm(player)) {
			return;
		}
		if (now % MEND_EVERY == 0 && player.getHealth() < player.getMaxHealth()) {
			player.heal(MEND);
		}
		if (now % LIMB_EVERY == 0) {
			com.jaymospowers.core.Dismember.regrow(player, false);
		}
	}
}
