package com.jaymoskingdoms.fight.combat;

import com.jaymoskingdoms.player.skills.BruteRage;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.Heritage;
import net.minecraft.world.entity.player.Player;

/**
 * Who tears with their bare hands, for Jaymo's Powers' tearing executions (its {@code core.finisher.Tears}, by
 * reflection: Andy, on Limb by Limb's spine tear, "it should also be an execution for a raging brute or Orc", and on its
 * split, "as a raging brute or orc execution"). One of orc blood ({@link Heritage.Kind#ORC}, born to it on the "Raised by
 * another people" road; a half-orc keeps a man's blood and hands) at any time, and a Brute while the rage burns
 * ({@link BruteRage#raging}). Nothing is kept here.
 */
public final class BruteTears {
	private BruteTears() {
	}

	/** Whether {@code player} may pick the tears on the Executions page at all: of orc blood, or a Brute, raging or not. */
	public static boolean mayTear(Player player) {
		return Heritage.is(player, Heritage.Kind.ORC) || Classes.is(player, PlayerClass.BRUTE);
	}

	/** Whether {@code player}'s bare hands tear now: of orc blood, or a Brute in a rage. */
	public static boolean tearing(Player player) {
		return Heritage.is(player, Heritage.Kind.ORC) || Classes.is(player, PlayerClass.BRUTE) && BruteRage.raging(player) > 0;
	}
}
