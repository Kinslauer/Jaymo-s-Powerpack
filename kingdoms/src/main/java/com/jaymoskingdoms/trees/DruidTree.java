package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.DRUID;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.FaithExtras;
import com.jaymoskingdoms.GreenArts;
import com.jaymoskingdoms.SizeArts;
import com.jaymoskingdoms.Spores;
import com.jaymoskingdoms.WildShapes;
import com.jaymoskingdoms.WoodWalk;
import java.util.List;
import java.util.Set;

/**
 * The Druid's wild shapes ({@link WildShapes}): More Shapes, Long Shape, Fox and Stag, the Circle of the Moon or of the Land
 * at 10 (or the Circle of Spores), Pack Leader, Barkskin and the Elder Shape at the top. One shape (the first beast studied) is the Druid's from the
 * start.
 */
final class DruidTree {
	private DruidTree() {
	}

	static void build() {
		Set<PlayerClass> druid = Set.of(DRUID);
		ClassTrees.add(WildShapes.SHAPES, druid, 3, 2, 0, 0, 2, List.of(), List.of());
		ClassTrees.add(WildShapes.LONG_KEY, druid, 1, 2, 3, 1, 1, List.of(), List.of());
		ClassTrees.add(WildShapes.FOXSTAG, druid, 1, 2, 5, 2, 3, List.of(), List.of());
		ClassTrees.add(WildShapes.MOON, druid, 1, 3, 10, 3, 1, List.of(), List.of(WildShapes.LAND, Spores.KEY));
		ClassTrees.add(WildShapes.LAND, druid, 1, 3, 10, 3, 3, List.of(), List.of(WildShapes.MOON, Spores.KEY));
		ClassTrees.add(Spores.KEY, druid, 1, 3, 10, 3, 2, List.of(), List.of(WildShapes.MOON, WildShapes.LAND));
		ClassTrees.add(WildShapes.INSTINCT, druid, 1, 1, 6, 4, 1, List.of(), List.of());
		ClassTrees.add(WildShapes.PACK, druid, 1, 2, 12, 4, 2, List.of(), List.of());
		ClassTrees.add(WildShapes.BARK, druid, 1, 2, 15, 5, 2, List.of(), List.of());
		ClassTrees.add(WildShapes.ELDER, druid, 1, 3, 20, 6, 2, List.of(), List.of());
		// the last rank: nature's rites cast in a shape
		ClassTrees.add(WildShapes.RITES, druid, 1, 3, ClassTrees.MAX_LEVEL, 8, 2, List.of(WildShapes.ELDER), List.of());
		// patch 8: the extras
		ClassTrees.add(FaithExtras.TONGUE, druid, 1, 2, 3, 1, 3, List.of(), List.of());
		ClassTrees.add(FaithExtras.THUMB, druid, 1, 2, 8, 2, 1, List.of(), List.of());
		ClassTrees.add(FaithExtras.THICK_HIDE, druid, 1, 3, 18, 6, 1, List.of(), List.of(FaithExtras.SWIFT_PAWS));
		ClassTrees.add(FaithExtras.SWIFT_PAWS, druid, 1, 3, 18, 6, 3, List.of(), List.of(FaithExtras.THICK_HIDE));
		ClassTrees.add(FaithExtras.WILD_HEART, druid, 1, 3, 22, 7, 2, List.of(), List.of());
		// the folded Awakening rows: the green arts (the left edge) and the seven sizes (the right); a point a rank, so the
		// tree doesn't hold far more than a Druid can buy
		ClassTrees.add(GreenArts.GREEN, druid, 1, 1, 3, 1, 0, List.of(), List.of());
		ClassTrees.add(GreenArts.BLOOM, druid, 1, 1, 8, 3, 0, List.of(GreenArts.GREEN), List.of());
		ClassTrees.add(WoodWalk.KEY, druid, 1, 1, 12, 5, 0, List.of(GreenArts.GREEN), List.of());
		ClassTrees.add(SizeArts.SIZES, druid, 3, 1, 5, 2, 4, List.of(), List.of());
		ClassTrees.add(SizeArts.RAY, druid, 1, 1, 12, 4, 4, List.of(SizeArts.SIZES), List.of());
	}
}
