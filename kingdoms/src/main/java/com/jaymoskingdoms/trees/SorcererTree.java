package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.SORCERER;

import com.jaymoskingdoms.player.skills.ArcaneExtras;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Sigils;
import com.jaymoskingdoms.player.skills.Skills.Perk;
import com.jaymoskingdoms.SorcererElements;
import java.util.List;
import java.util.Set;

/**
 * The Sorcerer's tree: the sigil is theirs from the start (a tap of the class key, {@link Sigils}); Sigilcraft grows it,
 * the Imbue is learned at 5, two crossroads (Ward Sigil or Twin Imbue at 10, Elemental Burst or Lingering Imbue at 15),
 * Absorbing (the old Sorcery page) with Forbidden Arts after it, and Etched Blade at the top.
 */
final class SorcererTree {
	private SorcererTree() {
	}

	static void build() {
		Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> sorcerer = Set.of(SORCERER);
		ClassTrees.add(Sigils.CRAFT, sorcerer, 3, 2, 0, 0, 1, List.of(), List.of());
		ClassTrees.moved(Perk.SORCERY, sorcerer, 0, 0, 3);
		ClassTrees.moved(Perk.KILLING_CLEAVE_SORCERY, sorcerer, 24, 6, 3, "sorcery");
		ClassTrees.add(Sigils.IMBUE, sorcerer, 1, 2, 5, 1, 1, List.of(), List.of());
		ClassTrees.add(Sigils.WARD, sorcerer, 1, 2, 10, 2, 0, List.of(Sigils.CRAFT), List.of(Sigils.TWIN));
		ClassTrees.add(Sigils.TWIN, sorcerer, 1, 2, 10, 2, 2, List.of(Sigils.IMBUE), List.of(Sigils.WARD));
		ClassTrees.moved(Perk.FORBIDDEN_ARTS, sorcerer, 10, 2, 3, "sorcery");
		ClassTrees.add(Sigils.BURST, sorcerer, 1, 2, 15, 3, 0, List.of(Sigils.IMBUE), List.of(Sigils.LINGER));
		ClassTrees.add(Sigils.LINGER, sorcerer, 1, 2, 15, 3, 2, List.of(Sigils.IMBUE), List.of(Sigils.BURST));
		ClassTrees.add(Sigils.ETCHED, sorcerer, 1, 3, 20, 5, 1, List.of(Sigils.IMBUE), List.of());
		// a Sorcerer who had the old Sorcery page could imbue: they keep it
		ClassTrees.keptIf(SORCERER, Perk.SORCERY.key(), Sigils.IMBUE);
		// patch 8: the extras
		ClassTrees.add(ArcaneExtras.HIDE, sorcerer, 2, 2, 3, 1, 3, List.of(), List.of());
		ClassTrees.add(ArcaneExtras.QUICK_KEY, sorcerer, 1, 2, 8, 2, 4, List.of(), List.of());
		ClassTrees.add(ArcaneExtras.CHAIN, sorcerer, 1, 3, 12, 3, 4, List.of(), List.of());
		ClassTrees.add(ArcaneExtras.MEMORY, sorcerer, 1, 2, 18, 4, 1, List.of(Sigils.IMBUE), List.of());
		ClassTrees.add(ArcaneExtras.WELL_KEY, sorcerer, 1, 3, 22, 6, 2, List.of(), List.of());
		// RPG classes patch 7: the Avatar, a spell that lands may wake its element's echo
		ClassTrees.add(com.jaymoskingdoms.Avatar.AVATAR, sorcerer, 1, 3, 20, 5, 3, List.of(), List.of());
		// the Mage's fire and frost passives, for a Sorcerer of fire or of ice (SorcererElements): three either/or pairs each
		List<String> imbue = List.of(Sigils.IMBUE);
		pair(sorcerer, SorcererElements.SCORCHING, SorcererElements.HOT_IMPACT, 5, 1, 7, 0, imbue);
		pair(sorcerer, SorcererElements.FLAME_TRAP, SorcererElements.BLAZING, 8, 1, 8, 0, imbue);
		pair(sorcerer, SorcererElements.ERUPTION, SorcererElements.FLAME_WARD, 14, 2, 9, 0, imbue);
		pair(sorcerer, SorcererElements.CHILL, SorcererElements.FROSTBITE, 5, 1, 7, 3, imbue);
		pair(sorcerer, SorcererElements.FROST_TRAP, SorcererElements.REFLEX, 8, 1, 8, 3, imbue);
		pair(sorcerer, SorcererElements.COLD_SNAP, SorcererElements.FROST_WARD, 14, 2, 9, 3, imbue);
		// (Mythos c2) a fire Sorcerer's Flame Volley (in the sigil tap's place while ready) and Flame Shot (after a shot lands)
		ClassTrees.add(com.jaymoskingdoms.FireVolleys.VOLLEY, sorcerer, 1, 2, 12, 10, 0, List.of(), List.of());
		ClassTrees.add(com.jaymoskingdoms.FireVolleys.SHOT, sorcerer, 1, 2, 12, 10, 1, List.of(), List.of());
	}

	/** Two perks side by side at {@code row}, from column {@code col}: one or the other. */
	private static void pair(Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> classes, String a, String b, int level, int cost, int row, int col,
		List<String> requires) {
		ClassTrees.add(a, classes, 1, cost, level, row, col, requires, List.of(b));
		ClassTrees.add(b, classes, 1, cost, level, row, col + 1, requires, List.of(a));
	}
}
