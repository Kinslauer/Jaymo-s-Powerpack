package com.jaymospowers.power.nanite.form;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.HangingLimbs;
import net.minecraft.server.level.ServerPlayer;

/**
 * The scout swarm mends the body (Andy 2026-12-13, with a clip of a swarm missing a limb: "When users are a swarm, they
 * should repair any limb that was missing ... the cubes taking the time to recoalesce into the form"). Come apart into a
 * swarm and every limb you had lost, or that hung by a strip, is part of the body again: when the swarm pulls back
 * together, the cubes rebuild it, the limb coalescing last, out from the stump (the client's {@code CubeCloud#backTogether}).
 * A wooden or iron limb comes off once the real one is back, as for any regrowth. Downed, a nanite body still only mends
 * slowly ({@link SwarmDown}).
 */
public final class SwarmMend {
	/**
	 * How long the swarm has been out before the body counts as whole again (ticks): long enough for everyone's game to have
	 * seen the body come apart as it was, so the limb is rebuilt in front of them on the way back.
	 */
	public static final int AFTER = 10;

	private SwarmMend() {
	}

	/** (Each tick {@code player} has been a swarm for {@link #AFTER} or more) Lost and hanging limbs, whole again. */
	public static void rebuild(final ServerPlayer player) {
		final int hanging = HangingLimbs.hanging(player);
		if (hanging != 0) {
			HangingLimbs.clear(player, hanging);
		}
		final int lost = Dismember.missing(player);
		if (lost != 0) {
			// quietly: no leafy regrowth here, the limb is the swarm's own cubes (they show it on the way back together)
			Dismember.regrowQuietly(player, lost);
		}
	}
}
