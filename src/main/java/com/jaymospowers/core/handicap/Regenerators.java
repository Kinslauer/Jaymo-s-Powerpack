package com.jaymospowers.core.handicap;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Powers;
import net.minecraft.server.level.ServerPlayer;

/**
 * Andy (2026-12-21, his Limb by Limb picks): "smoke, darktide, and other limb regenerators only crawl until they next use
 * their ability." A body that reforms or regrows itself is held to a crawl for want of legs only until the next time its
 * owner uses an ability: then the legs are back (Dismember's own regrowth, with its show) and Crutches stands them up.
 * Our own code.
 * <p>Who reforms ({@link #regenerates}): a Smoke or a Darktide; a Verdant (the Z Fighter lineage, or Kingdoms' heritage);
 * Kingdoms' Bio-built and Rubber-folk; anyone whose symbiote is awake in them. Nanites (the swarm rebuilds the body when it
 * goes to swarm) and the Xenoform's mending forms (Slipfin's and Brinecrown's regrowth is itself an ability) already reform
 * on their own abilities, so they're left as they are.
 * <p>A use ({@link #abilityUsed}): a press of one of the power's keys, its Power Mode key or its ascended key that the power
 * takes (not locked, not silenced: {@code Powers#key}, {@code Powers#mode}, {@code Powers#ultimate}), or of Kingdoms'
 * heritage key or a tile of its heritage wheel (Kingdoms calls this by name).
 */
public final class Regenerators {
	private static final String HERITAGE = "jaymoskingdoms_heritage_";

	private Regenerators() {
	}

	/** Whether {@code player}'s body reforms itself (see the class). */
	public static boolean regenerates(ServerPlayer player) {
		Power power = Powers.of(player);
		if (power != null) {
			String id = power.id().getPath();
			if (id.equals("smoke") || id.equals("darktide")) {
				return true;
			}
		}
		if (com.jaymospowers.power.zfighter.ZFighterLineage.of(player) == com.jaymospowers.power.zfighter.ZFighterLineage.VERDANT) {
			return true;
		}
		var tags = player.entityTags();
		if (tags.contains(HERITAGE + "verdant") || tags.contains(HERITAGE + "biobuilt") || tags.contains(HERITAGE + "rubberfolk")) {
			return true;
		}
		return com.jaymospowers.power.web.WebSymbiote.isBonded(player) && !com.jaymospowers.power.web.WebSymbioteBond.dormant(player);
	}

	/**
	 * {@code player} just used an ability: a regenerator held to a crawl for want of legs gets them back. True if they did
	 * (Kingdoms' heritage key goes on to do what it does either way).
	 */
	public static boolean abilityUsed(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !PlayerHandicaps.of(player).isCrawling() || !regenerates(player)) {
			return false;
		}
		// only the legs: whatever else is gone stays gone until the body's own regrowth gets to it
		return Dismember.regrow(player, true, Dismember.missing(player) & ~Dismember.LEGS);
	}
}
