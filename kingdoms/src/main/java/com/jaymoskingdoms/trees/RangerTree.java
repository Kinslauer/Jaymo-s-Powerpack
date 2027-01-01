package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.MARKSMAN;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.RANGER;

import com.jaymoskingdoms.player.skills.ArcherSkills;
import com.jaymoskingdoms.player.skills.ArcherWays;
import com.jaymoskingdoms.player.skills.ClassForks;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.RangedArts;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.player.skills.Skills.Perk;
import java.util.List;
import java.util.Set;

/**
 * The Ranger's tree: Archery, moved off Survival and the Ranger's alone now (the Bear Trap and the net are shared, see their
 * trees), the Beast Master at 10 ({@link ClassForks#BEASTS}; the Hunter's road that stood beside it is its own class now,
 * {@link HunterTree}), and the extras.
 * <p>
 * Below all of it, the crossroads at 15 (RPG classes patch 5, {@link ArcherWays}): bounty hunter on the left, frost tracker
 * down the middle, war bowman on the right, each way's perks and skills under it.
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
		// at 10: the Beast Master (the Hunter is a class of its own now, HunterTree)
		ClassTrees.add(ClassForks.BEASTS, Set.of(RANGER), 1, 3, 10, 5, 2, List.of(), List.of());
		// patch 8: the extras
		ClassTrees.add(RogueExtras.EYE, Set.of(RANGER), 3, 2, 0, 0, 1, List.of(), List.of());
		ClassTrees.add(RogueExtras.DRESS, Set.of(RANGER), 1, 2, 3, 0, 3, List.of(), List.of());
		ClassTrees.add(RogueExtras.FLETCH, Set.of(RANGER), 1, 2, 8, 2, 4, List.of(), List.of());
		ClassTrees.add(RogueExtras.STALKER, Set.of(RANGER), 1, 3, 18, 6, 1, List.of(), List.of(RogueExtras.WARDEN));
		ClassTrees.add(RogueExtras.WARDEN, Set.of(RANGER), 1, 3, 18, 6, 3, List.of(), List.of(RogueExtras.STALKER));
		ClassTrees.add(RogueExtras.HEART, Set.of(RANGER), 1, 3, 22, 7, 2, List.of(), List.of());
		// (Avatar Addon) the wind bends every shot toward what you aim near
		ClassTrees.add(com.jaymoskingdoms.AirArts.RANGER_GUIDANCE, Set.of(RANGER), 1, 2, 12, 7, 0, List.of(), List.of());
		// ranged arts (Mercenaries & Artificers): Cadence for Ranger, Deadeye / Frost Shot / Searing Shot shared with Marksman
		Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> ranged = Set.of(RANGER, MARKSMAN);
		ClassTrees.add(RangedArts.CADENCE, Set.of(RANGER), 1, 2, 6, 8, 0, List.of(), List.of());
		ClassTrees.add(RangedArts.nodeOf(RangedArts.DEADEYE), ranged, 1, 2, 10, 8, 1, List.of(), List.of());
		ClassTrees.add(RangedArts.nodeOf(RangedArts.FROST_SHOT), ranged, 1, 2, 12, 8, 2, List.of(), List.of());
		ClassTrees.add(RangedArts.nodeOf(RangedArts.SEARING_SHOT), ranged, 1, 2, 12, 8, 3, List.of(), List.of());
		archerWays();
	}

	/** RPG classes patch 5: the second crossroads at 15, a row of three, and each way's perks and skills under it, below the spell upgrades. */
	private static void archerWays() {
		Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> ranger = Set.of(RANGER);
		ClassTrees.add(ClassForks.BOUNTY, ranger, 1, 3, 15, 20, 0, List.of(), List.of(ClassForks.FROST, ClassForks.WAR));
		ClassTrees.add(ClassForks.FROST, ranger, 1, 3, 15, 20, 2, List.of(), List.of(ClassForks.BOUNTY, ClassForks.WAR));
		ClassTrees.add(ClassForks.WAR, ranger, 1, 3, 15, 20, 4, List.of(), List.of(ClassForks.BOUNTY, ClassForks.FROST));
		// the bounty hunter, the two left columns
		List<String> bounty = List.of(ClassForks.BOUNTY);
		ClassTrees.add(ArcherWays.QUICK_DRAW, ranger, 1, 2, 15, 21, 0, bounty, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.RICOCHET), ranger, 1, 2, 16, 21, 1, bounty, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.CRIPPLE), ranger, 1, 2, 17, 22, 0, bounty, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.VANISH), ranger, 1, 3, 19, 22, 1, bounty, List.of());
		// the frost tracker, down the middle (the polar bond only with the Beast Master's road too)
		List<String> frost = List.of(ClassForks.FROST);
		ClassTrees.add(ArcherWays.CHILL, ranger, 1, 2, 15, 21, 2, frost, List.of());
		ClassTrees.add(ArcherWays.SHATTER, ranger, 1, 2, 17, 22, 2, List.of(ArcherWays.CHILL), List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.VOLLEY), ranger, 1, 2, 18, 23, 2, frost, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.ICE_BURST), ranger, 1, 3, 20, 24, 2, frost, List.of());
		ClassTrees.add(ArcherWays.POLAR, ranger, 1, 2, 16, 25, 2, List.of(ClassForks.FROST, ClassForks.BEASTS), List.of());
		// the war bowman, the two right columns
		List<String> war = List.of(ClassForks.WAR);
		ClassTrees.add(ArcherWays.POINT_BLANK, ranger, 1, 2, 15, 21, 3, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.DOUBLE_NOCK), ranger, 1, 2, 16, 21, 4, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.PIN_SHOT), ranger, 1, 2, 17, 22, 3, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.FIRE_ARROW), ranger, 1, 2, 18, 22, 4, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.POWDER_KEG), ranger, 1, 2, 19, 23, 3, war, List.of());
		ClassTrees.add(ArcherSkills.nodeOf(ArcherSkills.LINE_OF_FIRE), ranger, 1, 3, 20, 23, 4,
			List.of(ClassForks.WAR, ArcherSkills.nodeOf(ArcherSkills.FIRE_ARROW)), List.of());
	}
}
