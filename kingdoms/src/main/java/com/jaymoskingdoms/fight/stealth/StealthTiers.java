package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.WorldTiers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth picks d1 and d2 (2026-12-17, from the Assassin's Creed AI video: "the difficulty sharpens stealth as well as
 * combat"): stealth follows your world tier ({@link WorldTiers}). The Hearth is as it always was; each tier past it is a step
 * sharper ({@link #SHARP}: Borderlands +10%, Wildlands +25%, Dread +40%, Legend +60%). It sharpens how fast people and
 * monsters notice you ({@link ThinkFirst}), how far they see you ({@link Senses#sight}), how long they search
 * ({@link Senses.SearchGoal}), how long a camp's alert lasts ({@link CampAlarm}) and how far word of you spreads
 * ({@link NpcEyes#share}). Looking up comes with the look-ups (pick s1).
 */
public final class StealthTiers {
	/** How much sharper each tier is, Hearth first. */
	static final double[] SHARP = {1.0, 1.10, 1.25, 1.40, 1.60};
	/** How far round a place (blocks) the players count for what happens there (a camp's alert). */
	static final double NEAR = 64.0;

	private StealthTiers() {
	}

	/** How much sharper stealth is against {@code player}: 1 in the Hearth, up to 1.6 in Legend; 1 for no one. */
	public static double sharp(@Nullable Player player) {
		if (player == null) {
			return 1.0;
		}
		int tier = WorldTiers.of(player).ordinal();
		return SHARP[Math.max(0, Math.min(SHARP.length - 1, tier))];
	}

	/** The sharpest of the players within {@link #NEAR} of {@code at} (1 when none). */
	public static double sharpest(ServerLevel level, Vec3 at) {
		double best = 1.0;
		for (Player p : level.players()) {
			if (!p.isSpectator() && p.position().distanceToSqr(at) <= NEAR * NEAR) {
				best = Math.max(best, sharp(p));
			}
		}
		return best;
	}
}
