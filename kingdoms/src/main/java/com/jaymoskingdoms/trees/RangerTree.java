package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.Classes.PlayerClass.RANGER;

import com.jaymoskingdoms.ArcherSkills;
import com.jaymoskingdoms.ArcherWays;
import com.jaymoskingdoms.ClassForks;
import com.jaymoskingdoms.ClassTrees;
import com.jaymoskingdoms.HunterAdrenaline;
import com.jaymoskingdoms.HunterRolls;
import com.jaymoskingdoms.HunterSigns;
import com.jaymoskingdoms.HunterStrongSigns;
import com.jaymoskingdoms.RogueExtras;
import com.jaymoskingdoms.Skills.Perk;
import com.jaymoskingdoms.forms.HunterCuts;
import java.util.List;
import java.util.Set;

/**
 * The Ranger's tree: Archery, moved off Survival and the Ranger's alone now (the Bear Trap and the net are shared, see their
 * trees), and a crossroads of its own at 10: Hunter or Beast Master ({@link ClassForks}). Under the Hunter's road: the signs, the
 * cuts and trance, and the roll tricks ({@link com.jaymoskingdoms.HunterWays}); below them the signs' strong forms (each
 * after its sign) and their pick-one upgrades ({@link HunterStrongSigns}).
 * <p>
 * Below all of it, the second crossroads at 15 (RPG classes patch 5, {@link ArcherWays}), taken whichever road was taken at 10:
 * bounty hunter on the left, frost tracker down the middle, war bowman on the right, each way's perks and skills under it.
 */
final class RangerTree {
	private RangerTree() {
	}

	static void build() {
		ClassTrees.moved(Perk.POWER_SHOT, Set.of(RANGER), 5, 1, 1);
		ClassTrees.moved(Perk.ENTANGLING_ROOTS, Set.of(RANGER), 5, 1, 3);
		ClassTrees.moved(Perk.BARRAGE, Set.of(RANGER), 9, 3, 1, "power_shot");
		ClassTrees.moved(Perk.SPIRIT_WOLF, Set.of(RANGER), 9, 3, 3, "entangling_roots");
		ClassTrees.moved(Perk.MAGIC_ARROW, Set.of(RANGER), 13, 4, 1, "barrage");
		ClassTrees.moved(Perk.RAIN_OF_ARROWS, Set.of(RANGER), 13, 4, 3, "spirit_wolf");
		// the crossroads at 10: Hunter or Beast Master
		ClassTrees.add(ClassForks.HUNTER, Set.of(RANGER), 1, 3, 10, 5, 1, List.of(), List.of(ClassForks.BEASTS));
		ClassTrees.add(ClassForks.BEASTS, Set.of(RANGER), 1, 3, 10, 5, 3, List.of(), List.of(ClassForks.HUNTER));
		// patch 8: the extras
		ClassTrees.add(RogueExtras.EYE, Set.of(RANGER), 3, 2, 0, 0, 1, List.of(), List.of());
		ClassTrees.add(RogueExtras.DRESS, Set.of(RANGER), 1, 2, 3, 0, 3, List.of(), List.of());
		ClassTrees.add(RogueExtras.FLETCH, Set.of(RANGER), 1, 2, 8, 2, 4, List.of(), List.of());
		ClassTrees.add(RogueExtras.STALKER, Set.of(RANGER), 1, 3, 18, 6, 1, List.of(), List.of(RogueExtras.WARDEN));
		ClassTrees.add(RogueExtras.WARDEN, Set.of(RANGER), 1, 3, 18, 6, 3, List.of(), List.of(RogueExtras.STALKER));
		ClassTrees.add(RogueExtras.HEART, Set.of(RANGER), 1, 3, 22, 7, 2, List.of(), List.of());
		// Hunter's Road 10: the Hunter's signs, a row of five under the Hunter's crossroads (only the Hunter's road opens them)
		List<String> road = List.of(ClassForks.HUNTER);
		ClassTrees.add(HunterSigns.SHOVE, Set.of(RANGER), 1, 1, 10, 8, 0, road, List.of());
		ClassTrees.add(HunterSigns.FLAME, Set.of(RANGER), 1, 1, 12, 8, 1, road, List.of());
		ClassTrees.add(HunterSigns.WARD, Set.of(RANGER), 1, 2, 14, 8, 2, road, List.of());
		ClassTrees.add(HunterSigns.GLYPH, Set.of(RANGER), 1, 2, 16, 8, 3, road, List.of());
		ClassTrees.add(HunterSigns.CHARM, Set.of(RANGER), 1, 2, 18, 8, 4, road, List.of());
		// the Hunter's cuts and the battle trance, on the Spell Engine bar with a sword in hand (HunterCuts)
		ClassTrees.add(HunterCuts.LUNGE, Set.of(RANGER), 1, 1, 10, 9, 0, road, List.of());
		ClassTrees.add(HunterCuts.OVERHEAD, Set.of(RANGER), 1, 2, 12, 9, 1, road, List.of());
		ClassTrees.add(HunterCuts.SPIN, Set.of(RANGER), 1, 2, 14, 9, 2, road, List.of());
		ClassTrees.add(HunterAdrenaline.TRANCE, Set.of(RANGER), 1, 2, 16, 9, 3, road, List.of());
		// the roll tricks: a crossroads of three, one taken
		ClassTrees.add(HunterRolls.GLYPH, Set.of(RANGER), 1, 1, 15, 10, 1, road, List.of(HunterRolls.FLAME, HunterRolls.FOOTWORK));
		ClassTrees.add(HunterRolls.FLAME, Set.of(RANGER), 1, 1, 15, 10, 2, road, List.of(HunterRolls.GLYPH, HunterRolls.FOOTWORK));
		ClassTrees.add(HunterRolls.FOOTWORK, Set.of(RANGER), 1, 1, 15, 10, 3, road, List.of(HunterRolls.GLYPH, HunterRolls.FLAME));
		// RPG classes patch 2: each sign's strong form (its key held), under the row of signs and after its sign
		for (int i = 0; i < HunterSigns.SIGNS.size(); i++) {
			ClassTrees.add(HunterStrongSigns.STRONG.get(i), Set.of(RANGER), 1, 2, 14 + 2 * i, 11, i, List.of(HunterSigns.SIGNS.get(i)), List.of());
		}
		// and the upgrades: a pick of two for Shove, Flame and Ward (side by side, a crossroads), one rank for the Glyph and the Charm
		ClassTrees.add(HunterStrongSigns.SHOVE_CHILL, Set.of(RANGER), 1, 2, 16, 12, 0, List.of(HunterSigns.SHOVE), List.of(HunterStrongSigns.SHOVE_STUN));
		ClassTrees.add(HunterStrongSigns.SHOVE_STUN, Set.of(RANGER), 1, 2, 16, 12, 1, List.of(HunterSigns.SHOVE), List.of(HunterStrongSigns.SHOVE_CHILL));
		ClassTrees.add(HunterStrongSigns.FLAME_SOFTEN, Set.of(RANGER), 1, 2, 18, 12, 2, List.of(HunterSigns.FLAME), List.of(HunterStrongSigns.FLAME_LEAP));
		ClassTrees.add(HunterStrongSigns.FLAME_LEAP, Set.of(RANGER), 1, 2, 18, 12, 3, List.of(HunterSigns.FLAME), List.of(HunterStrongSigns.FLAME_SOFTEN));
		ClassTrees.add(HunterStrongSigns.GLYPH_LONG, Set.of(RANGER), 1, 2, 20, 12, 4, List.of(HunterSigns.GLYPH), List.of());
		ClassTrees.add(HunterStrongSigns.WARD_BURST, Set.of(RANGER), 1, 2, 20, 13, 1, List.of(HunterSigns.WARD), List.of(HunterStrongSigns.WARD_THROW));
		ClassTrees.add(HunterStrongSigns.WARD_THROW, Set.of(RANGER), 1, 2, 20, 13, 2, List.of(HunterSigns.WARD), List.of(HunterStrongSigns.WARD_BURST));
		ClassTrees.add(HunterStrongSigns.CHARM_SPREAD, Set.of(RANGER), 1, 2, 22, 13, 4, List.of(HunterSigns.CHARM), List.of());
		archerWays();
	}

	/** RPG classes patch 5: the second crossroads at 15, a row of three, and each way's perks and skills under it. */
	private static void archerWays() {
		Set<com.jaymoskingdoms.Classes.PlayerClass> ranger = Set.of(RANGER);
		ClassTrees.add(ClassForks.BOUNTY, ranger, 1, 3, 15, 14, 0, List.of(), List.of(ClassForks.FROST, ClassForks.WAR));
		ClassTrees.add(ClassForks.FROST, ranger, 1, 3, 15, 14, 2, List.of(), List.of(ClassForks.BOUNTY, ClassForks.WAR));
		ClassTrees.add(ClassForks.WAR, ranger, 1, 3, 15, 14, 4, List.of(), List.of(ClassForks.BOUNTY, ClassForks.FROST));
		// the bounty hunter, the two left columns
		List<String> bounty = List.of(ClassForks.BOUNTY);
		ClassTrees.add(ArcherWays.QUICK_DRAW, ranger, 1, 2, 15, 15, 0, bounty, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.RICOCHET), ranger, 1, 2, 16, 15, 1, bounty, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.CRIPPLE), ranger, 1, 2, 17, 16, 0, bounty, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.VANISH), ranger, 1, 3, 19, 16, 1, bounty, List.of());
		// the frost tracker, down the middle (the polar bond only with the Beast Master's road too)
		List<String> frost = List.of(ClassForks.FROST);
		ClassTrees.add(ArcherWays.CHILL, ranger, 1, 2, 15, 15, 2, frost, List.of());
		ClassTrees.add(ArcherWays.SHATTER, ranger, 1, 2, 17, 16, 2, List.of(ArcherWays.CHILL), List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.VOLLEY), ranger, 1, 2, 18, 17, 2, frost, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.ICE_BURST), ranger, 1, 3, 20, 18, 2, frost, List.of());
		ClassTrees.add(ArcherWays.POLAR, ranger, 1, 2, 16, 19, 2, List.of(ClassForks.FROST, ClassForks.BEASTS), List.of());
		// the war bowman, the two right columns
		List<String> war = List.of(ClassForks.WAR);
		ClassTrees.add(ArcherWays.POINT_BLANK, ranger, 1, 2, 15, 15, 3, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.DOUBLE_NOCK), ranger, 1, 2, 16, 15, 4, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.PIN_SHOT), ranger, 1, 2, 17, 16, 3, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.FIRE_ARROW), ranger, 1, 2, 18, 16, 4, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.POWDER_KEG), ranger, 1, 2, 19, 17, 3, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.LINE_OF_FIRE), ranger, 1, 3, 20, 17, 4,
			List.of(ClassForks.WAR, ArcherSkills.nodeOf(ArcherSkills.FIRE_ARROW)), List.of());
	}
}
