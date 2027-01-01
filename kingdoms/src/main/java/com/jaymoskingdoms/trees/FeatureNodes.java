package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.ARTIFICER;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.BRUTE;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.DRUID;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.MAGE;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.MONK;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.PALADIN;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.RANGER;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.THIEF;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.WARLOCK;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.WARLORD;

import com.jaymoskingdoms.player.skills.ClassFeatures;
import com.jaymoskingdoms.player.skills.ClassTrees;
import java.util.List;
import java.util.Set;

/**
 * Fifth-edition class features on the class trees ({@link ClassFeatures}), each in a free cell of its class's tree: the
 * Warlord's fighter and bard features, the Thief's rogue features, and one or two for the other classes.
 */
final class FeatureNodes {
	private FeatureNodes() {
	}

	static void build() {
		// Warlord (cols 0-2)
		ClassTrees.add(ClassFeatures.WL_WIND, Set.of(WARLORD), 1, 2, 3, 1, 0, List.of(), List.of());
		ClassTrees.add(ClassFeatures.WL_INSPIRE, Set.of(WARLORD), 1, 2, 8, 3, 2, List.of(), List.of());
		ClassTrees.add(ClassFeatures.WL_SURGE, Set.of(WARLORD), 1, 3, 12, 4, 1, List.of(), List.of());
		ClassTrees.add(ClassFeatures.WL_INDOM, Set.of(WARLORD), 1, 3, 18, 5, 2, List.of(), List.of());
		ClassTrees.add(ClassFeatures.WL_WARSONG, Set.of(WARLORD), 1, 3, 22, 7, 0, List.of(), List.of(ClassFeatures.WL_WARDSONG));
		ClassTrees.add(ClassFeatures.WL_WARDSONG, Set.of(WARLORD), 1, 3, 22, 7, 2, List.of(), List.of(ClassFeatures.WL_WARSONG));
		// Thief
		ClassTrees.add(ClassFeatures.THIEF_CUNNING, Set.of(THIEF), 1, 2, 3, 1, 0, List.of(), List.of());
		ClassTrees.add(ClassFeatures.THIEF_FLANK, Set.of(THIEF), 1, 2, 5, 1, 4, List.of(), List.of());
		ClassTrees.add(ClassFeatures.THIEF_UNCANNY, Set.of(THIEF), 1, 3, 12, 3, 0, List.of(), List.of());
		ClassTrees.add(ClassFeatures.EVASION, Set.of(THIEF, MONK), 1, 3, 14, 3, 4, List.of(), List.of());
		// the rest
		ClassTrees.add(ClassFeatures.BR_DANGER, Set.of(BRUTE), 1, 2, 8, 2, 1, List.of(), List.of());
		ClassTrees.add(ClassFeatures.MAGE_RECOVERY, Set.of(MAGE), 1, 3, 12, 7, 3, List.of(), List.of());
		ClassTrees.add(ClassFeatures.PAL_HEALTH, Set.of(PALADIN), 1, 2, 8, 4, 1, List.of(), List.of());
		ClassTrees.add(ClassFeatures.MONK_PURITY, Set.of(MONK), 1, 2, 12, 3, 1, List.of(), List.of());
		ClassTrees.add(ClassFeatures.WLK_VIGOR, Set.of(WARLOCK), 1, 3, 8, 3, 1,
			List.of(), List.of(ClassFeatures.WLK_SHADOWS, ClassFeatures.WLK_AGONY));
		ClassTrees.add(ClassFeatures.WLK_SHADOWS, Set.of(WARLOCK), 1, 3, 8, 3, 3,
			List.of(), List.of(ClassFeatures.WLK_VIGOR, ClassFeatures.WLK_AGONY));
		ClassTrees.add(ClassFeatures.WLK_AGONY, Set.of(WARLOCK), 1, 3, 8, 2, 3,
			List.of(), List.of(ClassFeatures.WLK_VIGOR, ClassFeatures.WLK_SHADOWS));
		ClassTrees.add(ClassFeatures.RANGER_MARK, Set.of(RANGER), 1, 2, 8, 3, 2, List.of(), List.of());
		ClassTrees.add(ClassFeatures.DRU_RECOVERY, Set.of(DRUID), 1, 2, 8, 5, 1, List.of(), List.of());
		ClassTrees.add(ClassFeatures.ART_FLASH, Set.of(ARTIFICER), 1, 3, 12, 3, 2, List.of(), List.of());
	}
}
