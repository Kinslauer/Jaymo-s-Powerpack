package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.HUNTER;

import com.jaymoskingdoms.player.skills.ClassForks;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.world.hunters.HunterAdrenaline;
import com.jaymoskingdoms.world.hunters.HunterRolls;
import com.jaymoskingdoms.world.hunters.HunterSigns;
import com.jaymoskingdoms.world.hunters.HunterStrongSigns;
import com.jaymoskingdoms.forms.HunterCuts;
import java.util.List;
import java.util.Set;

/**
 * The Hunter's tree (Andy, 2026-12-02: "change it all to hunter, as they can multiclass and gain access to sigils and bombs,
 * where rangers dont", "yes based of witchers"). What stood under the Ranger's Hunter road, a class's own tree now, from level 1:
 * <ul>
 * <li>row 0: the Hunter's cuts and the battle trance on the Spell Engine bar ({@link HunterCuts}, {@link HunterAdrenaline}),
 * and Monster Lore ({@link ClassForks#HUNTER}: more harm to the Hunter's quarry, its trail read farther);</li>
 * <li>row 1: the five signs ({@link HunterSigns}), learned only with Mage or Warlock held too;</li>
 * <li>row 2: the roll tricks, a crossroads of three ({@link HunterRolls});</li>
 * <li>rows 3 to 5: each sign's strong form after its sign, and their pick-one upgrades ({@link HunterStrongSigns}).</li>
 * </ul>
 * Each kept the gaps between its levels it had on the Ranger's tree, moved down eight levels.
 */
final class HunterTree {
	/** How far down the old Ranger's-road levels move, now the Hunter starts at level 1. */
	private static final int EARLIER = 8;

	private HunterTree() {
	}

	static void build() {
		Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> hunter = Set.of(HUNTER);
		// the cuts and the battle trance (a sword in hand), and Monster Lore
		ClassTrees.add(HunterCuts.LUNGE, hunter, 1, 1, 1, 0, 0, List.of(), List.of());
		ClassTrees.add(HunterCuts.OVERHEAD, hunter, 1, 2, 12 - EARLIER, 0, 1, List.of(), List.of());
		ClassTrees.add(HunterCuts.SPIN, hunter, 1, 2, 14 - EARLIER, 0, 2, List.of(), List.of());
		ClassTrees.add(HunterAdrenaline.TRANCE, hunter, 1, 2, 16 - EARLIER, 0, 3, List.of(), List.of());
		ClassTrees.add(ClassForks.HUNTER, hunter, 1, 3, 10 - EARLIER, 0, 4, List.of(), List.of());
		// the signs, a row of five (only with Mage or Warlock, HunterSigns#learnable)
		ClassTrees.add(HunterSigns.SHOVE, hunter, 1, 1, 10 - EARLIER, 1, 0, List.of(), List.of());
		ClassTrees.add(HunterSigns.FLAME, hunter, 1, 1, 12 - EARLIER, 1, 1, List.of(), List.of());
		ClassTrees.add(HunterSigns.WARD, hunter, 1, 2, 14 - EARLIER, 1, 2, List.of(), List.of());
		ClassTrees.add(HunterSigns.GLYPH, hunter, 1, 2, 16 - EARLIER, 1, 3, List.of(), List.of());
		ClassTrees.add(HunterSigns.CHARM, hunter, 1, 2, 18 - EARLIER, 1, 4, List.of(), List.of());
		// the roll tricks: a crossroads of three, one taken
		ClassTrees.add(HunterRolls.GLYPH, hunter, 1, 1, 15 - EARLIER, 2, 1, List.of(), List.of(HunterRolls.FLAME, HunterRolls.FOOTWORK));
		ClassTrees.add(HunterRolls.FLAME, hunter, 1, 1, 15 - EARLIER, 2, 2, List.of(), List.of(HunterRolls.GLYPH, HunterRolls.FOOTWORK));
		ClassTrees.add(HunterRolls.FOOTWORK, hunter, 1, 1, 15 - EARLIER, 2, 3, List.of(), List.of(HunterRolls.GLYPH, HunterRolls.FLAME));
		// each sign's strong form (its key held), under the row of signs and after its sign
		for (int i = 0; i < HunterSigns.SIGNS.size(); i++) {
			ClassTrees.add(HunterStrongSigns.STRONG.get(i), hunter, 1, 2, 14 + 2 * i - EARLIER, 3, i, List.of(HunterSigns.SIGNS.get(i)), List.of());
		}
		// and the upgrades: a pick of two for Shove, Flame and Ward (side by side, a crossroads), one rank for the Glyph and the Charm
		ClassTrees.add(HunterStrongSigns.SHOVE_CHILL, hunter, 1, 2, 16 - EARLIER, 4, 0, List.of(HunterSigns.SHOVE), List.of(HunterStrongSigns.SHOVE_STUN));
		ClassTrees.add(HunterStrongSigns.SHOVE_STUN, hunter, 1, 2, 16 - EARLIER, 4, 1, List.of(HunterSigns.SHOVE), List.of(HunterStrongSigns.SHOVE_CHILL));
		ClassTrees.add(HunterStrongSigns.FLAME_SOFTEN, hunter, 1, 2, 18 - EARLIER, 4, 2, List.of(HunterSigns.FLAME), List.of(HunterStrongSigns.FLAME_LEAP));
		ClassTrees.add(HunterStrongSigns.FLAME_LEAP, hunter, 1, 2, 18 - EARLIER, 4, 3, List.of(HunterSigns.FLAME), List.of(HunterStrongSigns.FLAME_SOFTEN));
		ClassTrees.add(HunterStrongSigns.GLYPH_LONG, hunter, 1, 2, 20 - EARLIER, 4, 4, List.of(HunterSigns.GLYPH), List.of());
		ClassTrees.add(HunterStrongSigns.WARD_BURST, hunter, 1, 2, 20 - EARLIER, 5, 1, List.of(HunterSigns.WARD), List.of(HunterStrongSigns.WARD_THROW));
		ClassTrees.add(HunterStrongSigns.WARD_THROW, hunter, 1, 2, 20 - EARLIER, 5, 2, List.of(HunterSigns.WARD), List.of(HunterStrongSigns.WARD_BURST));
		ClassTrees.add(HunterStrongSigns.CHARM_SPREAD, hunter, 1, 2, 22 - EARLIER, 5, 4, List.of(HunterSigns.CHARM), List.of());
	}
}
