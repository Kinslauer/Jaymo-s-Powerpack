package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.RANGER;
import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.THIEF;

import com.jaymoskingdoms.player.skills.ClassForks;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.fight.combat.Disciplines;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.player.skills.Skills.Perk;
import java.util.List;
import java.util.Set;

/**
 * The Thief's tree: the Rogue's Arts, moved off Stealth (the Bear Trap the Ranger's too, as it was the Survivalist's), and a
 * crossroads of its own at 10: Assassin or Acrobat ({@link ClassForks}).
 */
final class ThiefTree {
	/** The quick change of weapon in a fight (Jaymo's Powers' {@code combat.SwapString#NODE}). */
	static final String SWITCH = "thief_switch";

	private ThiefTree() {
	}

	static void build() {
		ClassTrees.moved(Perk.SLICE_AND_DICE, Set.of(THIEF), 5, 1, 1);
		ClassTrees.moved(Perk.SHOCK_POWDER, Set.of(THIEF), 5, 1, 3);
		ClassTrees.moved(Perk.BEAR_TRAP, Set.of(THIEF, RANGER), 9, 2, 2);
		ClassTrees.moved(Perk.SHADOW_STEP, Set.of(THIEF), 9, 2, 3, "shock_powder");
		ClassTrees.moved(Perk.MUTILATE, Set.of(THIEF), 13, 3, 1, "slice_and_dice");
		ClassTrees.moved(Perk.VANISH, Set.of(THIEF), 13, 3, 3, "shadow_step");
		// the crossroads at 10: Assassin or Acrobat
		ClassTrees.add(ClassForks.ASSASSIN, Set.of(THIEF), 1, 3, 10, 4, 1, List.of(), List.of(ClassForks.ACROBAT));
		ClassTrees.add(ClassForks.ACROBAT, Set.of(THIEF), 1, 3, 10, 4, 3, List.of(), List.of(ClassForks.ASSASSIN));
		// patch 8: the extras
		ClassTrees.add(RogueExtras.FINGERS, Set.of(THIEF), 3, 2, 0, 0, 1, List.of(), List.of());
		ClassTrees.add(RogueExtras.CASE, Set.of(THIEF), 1, 2, 3, 0, 3, List.of(), List.of());
		ClassTrees.add(RogueExtras.FENCE, Set.of(THIEF), 1, 2, 8, 2, 1, List.of(), List.of());
		// (defence disciplines) Snatch, as on Strength's Might: lifting a blade out of a hand is pickpocketing in a fight
		ClassTrees.add(Disciplines.SNATCH_NODE, Set.of(THIEF), 1, 2, 8, 1, 2, List.of(), List.of());
		ClassTrees.add(RogueExtras.STOREY, Set.of(THIEF), 1, 2, 12, 3, 2, List.of(), List.of());
		ClassTrees.add(RogueExtras.CUTPURSE, Set.of(THIEF), 1, 3, 18, 5, 1, List.of(), List.of(RogueExtras.SHADOW_BLADE));
		ClassTrees.add(RogueExtras.SHADOW_BLADE, Set.of(THIEF), 1, 3, 18, 5, 3, List.of(), List.of(RogueExtras.CUTPURSE));
		ClassTrees.add(RogueExtras.GHOST, Set.of(THIEF), 1, 3, 22, 6, 2, List.of("vanish"), List.of());
		// (stylish combat, Andy 2026-12-02: "for everyone else it is on the rogue arts tree") a weapon changed mid-string keeps
		// the string, and the next blow comes quick (Jaymo's Powers' combat.SwapString reads this node; Darktide and Arsenal have it free)
		ClassTrees.add(SWITCH, Set.of(THIEF), 1, 2, 3, 0, 2, List.of(), List.of());
		// (Mythos c2) Smoke Screen: a smoke bomb hides only your side, and the foes in it glow for you and your party
		ClassTrees.add(com.jaymoskingdoms.player.skills.SmokeScreen.NODE, Set.of(THIEF), 1, 2, 10, 4, 0, List.of(), List.of());
	}
}
