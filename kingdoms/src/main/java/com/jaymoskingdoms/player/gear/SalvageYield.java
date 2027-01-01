package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import net.minecraft.world.entity.player.Player;

/**
 * How much of what went into a thing comes back when {@code player} takes it apart in the inventory (Jaymo's Powers'
 * PullApart asks by reflection; Mythos k8, Andy's deconstruct picks): {@link #BASE} for anyone, a Tinkerer from
 * {@link #TINKER_FIRST} at level 1 to all of it at {@link #TINKER_FULL_LEVEL}, and the Survival perk Salvager
 * ({@link #SALVAGER}) by rank. The best of these counts.
 */
public final class SalvageYield {
	static final float BASE = 0.5F, TINKER_FIRST = 0.7F;
	static final int TINKER_FULL_LEVEL = 20;
	/** Salvager's share by rank (1 to 3). */
	static final float[] SALVAGER = {0.65F, 0.8F, 0.95F};

	private SalvageYield() {
	}

	/** The share (0 to 1) of what went into a thing that {@code player} gets back. */
	public static float share(Player player) {
		float best = BASE;
		if (Classes.is(player, Classes.PlayerClass.TINKERER)) {
			int level = Math.max(1, Math.min(TINKER_FULL_LEVEL, ClassTrees.level(player, Classes.PlayerClass.TINKERER)));
			best = Math.max(best, TINKER_FIRST + (1.0F - TINKER_FIRST) * (level - 1) / (TINKER_FULL_LEVEL - 1));
		}
		int rank = Math.min(SALVAGER.length, Skills.rank(player, Skills.Perk.SALVAGER));
		if (rank > 0) {
			best = Math.max(best, SALVAGER[rank - 1]);
		}
		return best;
	}
}
