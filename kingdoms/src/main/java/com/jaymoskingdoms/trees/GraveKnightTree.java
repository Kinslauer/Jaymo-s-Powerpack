package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.GraveKnight.BLOOD;
import static com.jaymoskingdoms.player.skills.GraveKnight.BLOODTIDE;
import static com.jaymoskingdoms.player.skills.GraveKnight.BONE_REND;
import static com.jaymoskingdoms.player.skills.GraveKnight.CALL;
import static com.jaymoskingdoms.player.skills.GraveKnight.COLD;
import static com.jaymoskingdoms.player.skills.GraveKnight.FROST;
import static com.jaymoskingdoms.player.skills.GraveKnight.GHOUL;
import static com.jaymoskingdoms.player.skills.GraveKnight.GRIP;
import static com.jaymoskingdoms.player.skills.GraveKnight.HEARTBLOW;
import static com.jaymoskingdoms.player.skills.GraveKnight.PESTILENCE;
import static com.jaymoskingdoms.player.skills.GraveKnight.PLAGUE;
import static com.jaymoskingdoms.player.skills.GraveKnight.RIME;
import static com.jaymoskingdoms.player.skills.GraveKnight.ROAD;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.GraveKnight;
import com.jaymoskingdoms.player.skills.PactArts;
import java.util.List;
import java.util.Set;

/**
 * The grave knight's branch ({@link GraveKnight}), one layout laid in two trees. Andy's ruling 4 ticked both homes: "Either road
 * opens the grave knight's way: a fallen Paladin (a broken oath never atoned, then a dark altar) or a Warlock who has the Reaper
 * pact and Pact of the Blade." The Paladin's copy sits below its spell upgrades and its road is only given at the altar; the
 * Warlock's sits below the Arcanum and its road needs the Blade (and the Reaper, {@link GraveKnight#blocked}). Each copy is under
 * its own keys, so each is paid from its own class's points; the two roads face each other, so one character takes it once.
 * <pre>
 *            road
 *     blood  frost  plague          (a crossroads of three)
 * grip heartblow rime pestilence call
 *     bloodtide cold
 *     bone rend       ghoul
 * </pre>
 */
final class GraveKnightTree {
	/** Where the Paladin's copy starts (below the spell upgrades, rows 10 to 19) and the Warlock's (below the Arcanum's row 6). */
	static final int PALADIN_TOP = 20, WARLOCK_TOP = 7;

	private GraveKnightTree() {
	}

	/** Lays {@code cls}'s copy of the branch from row {@code top} down. */
	static void build(PlayerClass cls, int top) {
		Set<PlayerClass> only = Set.of(cls);
		PlayerClass other = cls == PlayerClass.PALADIN ? PlayerClass.WARLOCK : PlayerClass.PALADIN;
		String road = GraveKnight.key(cls, ROAD);
		String blood = GraveKnight.key(cls, BLOOD), frost = GraveKnight.key(cls, FROST), plague = GraveKnight.key(cls, PLAGUE);
		List<String> roadNeeds = cls == PlayerClass.WARLOCK ? List.of(PactArts.BLADE) : List.of();
		ClassTrees.add(road, only, 1, 2, 10, top, 2, roadNeeds, List.of(GraveKnight.key(other, ROAD)));
		ClassTrees.add(blood, only, 1, 1, 10, top + 1, 1, List.of(road), List.of(frost, plague));
		ClassTrees.add(frost, only, 1, 1, 10, top + 1, 2, List.of(road), List.of(blood, plague));
		ClassTrees.add(plague, only, 1, 1, 10, top + 1, 3, List.of(road), List.of(blood, frost));
		ClassTrees.add(GraveKnight.key(cls, GRIP), only, 1, 1, 11, top + 2, 0, List.of(road), List.of());
		ClassTrees.add(GraveKnight.key(cls, HEARTBLOW), only, 1, 2, 12, top + 2, 1, List.of(blood), List.of());
		ClassTrees.add(GraveKnight.key(cls, RIME), only, 1, 2, 12, top + 2, 2, List.of(frost), List.of());
		ClassTrees.add(GraveKnight.key(cls, PESTILENCE), only, 1, 2, 12, top + 2, 3, List.of(plague), List.of());
		ClassTrees.add(GraveKnight.key(cls, CALL), only, 1, 1, 12, top + 2, 4, List.of(road), List.of());
		ClassTrees.add(GraveKnight.key(cls, BLOODTIDE), only, 1, 2, 15, top + 3, 1, List.of(GraveKnight.key(cls, HEARTBLOW)), List.of());
		ClassTrees.add(GraveKnight.key(cls, COLD), only, 1, 3, 16, top + 3, 2, List.of(GraveKnight.key(cls, RIME)), List.of());
		ClassTrees.add(GraveKnight.key(cls, BONE_REND), only, 1, 2, 18, top + 4, 1, List.of(GraveKnight.key(cls, BLOODTIDE)), List.of());
		ClassTrees.add(GraveKnight.key(cls, GHOUL), only, 1, 3, 20, top + 4, 3, List.of(GraveKnight.key(cls, PESTILENCE)), List.of());
	}
}
