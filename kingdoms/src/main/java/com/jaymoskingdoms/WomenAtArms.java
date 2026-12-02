package com.jaymoskingdoms;

import java.util.UUID;
import net.minecraft.util.RandomSource;

/**
 * Andy (2026-12-02): "I also want less female guards. they should be primarily male, with women running archery and guns in
 * the rates they do now." Only the sword-and-shield guard's trade (MCA's guard) leans male: of the women MCA's village
 * drafts as guards, only {@link #SHARE} in a hundred take it ({@link #mayGuard}, fixed for each woman so asking again never
 * changes it); the rest keep their own trade and MCA drafts someone else ({@code McaGuardsDraftMixin}). A new guard who
 * comes into the world with no sex set is a man but for {@link #SHARE} in a hundred ({@code McaGuardSexMixin}), and a town
 * enlisting a guard picks from its men first ({@code McaBridge#candidate}). Archers (MCA's archer), and the gunners among
 * them, are drafted from men and women alike, as before.
 */
public final class WomenAtArms {
	/** Out of a hundred melee guards, at most this many are women. */
	public static final int SHARE = 15;

	private WomenAtArms() {
	}

	/** Whether the woman {@code id} would take up a melee guard's trade (the same answer every time). */
	public static boolean mayGuard(UUID id) {
		long mix = id.getMostSignificantBits() * 31L ^ id.getLeastSignificantBits();
		return Math.floorMod(mix ^ mix >>> 29, 100L) < SHARE;
	}

	/** A new melee guard of no set sex: true if a woman. */
	public static boolean woman(RandomSource random) {
		return random.nextInt(100) < SHARE;
	}
}
