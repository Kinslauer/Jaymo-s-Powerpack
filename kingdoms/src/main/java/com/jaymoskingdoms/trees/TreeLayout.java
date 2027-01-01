package com.jaymoskingdoms.trees;

/**
 * Every class tree's nodes ({@link com.jaymoskingdoms.player.skills.ClassTrees}), one file per class: each adds its own perks and the old
 * pages that moved to it. Rows run down the class tab (roughly by the class level they need), columns 0 to 4 across.
 */
public final class TreeLayout {
	private TreeLayout() {
	}

	public static void build() {
		ThiefTree.build();
		MageTree.build();
		SorcererTree.build();
		RangerTree.build();
		HunterTree.build();
		WarfareTrees.build();
		MarksmanTree.build();
		TinkererTree.build();
		ArtificerTree.build();
		RiderTree.build();
		MonkTree.build();
		PaladinTree.build();
		ClericTree.build();
		DruidTree.build();
		WarlockTree.build();
		// the fifth-edition features, in free cells of each tree
		FeatureNodes.build();
		// the spell upgrades, below each class's own nodes
		SpellUpgradeNodes.build();
	}
}
