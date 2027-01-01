package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.TINKERER;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.TinkerPerks;
import com.jaymoskingdoms.player.skills.WarExtras;
import java.util.List;
import java.util.Set;

/**
 * The Workshop's right (the Tinkerer's column; the bench in the middle is in {@link MarksmanTree}): Spare Hands, Contraption
 * (rank 2 is Educated Guess), Dismantle, the Iron Pup and what it grows into at 18 (Iron Defender or Iron Hound), Imitation at
 * the top; Implant, and Steady Nerves after it. The craftsman's eye (the world tiers opened by level) costs no points ({@link TinkerPerks#eye}).
 */
final class TinkererTree {
	private TinkererTree() {
	}

	static void build() {
		Set<PlayerClass> tinkerer = Set.of(TINKERER);
		ClassTrees.add(TinkerPerks.HANDS, tinkerer, 2, 2, 0, 0, 4, List.of(), List.of());
		ClassTrees.add(TinkerPerks.CONTRAPTION, tinkerer, 2, 2, 5, 1, 4, List.of(), List.of());
		ClassTrees.add(TinkerPerks.DISMANTLE_KEY, tinkerer, 1, 2, 10, 2, 4, List.of(), List.of());
		ClassTrees.add(TinkerPerks.PUP, tinkerer, 1, 3, 12, 3, 3, List.of(), List.of());
		ClassTrees.add(TinkerPerks.DEFENDER, tinkerer, 1, 2, 18, 4, 3, List.of(TinkerPerks.PUP), List.of(TinkerPerks.HOUND));
		ClassTrees.add(TinkerPerks.HOUND, tinkerer, 1, 2, 18, 4, 4, List.of(TinkerPerks.PUP), List.of(TinkerPerks.DEFENDER));
		ClassTrees.add(TinkerPerks.IMITATION, tinkerer, 1, 3, 22, 5, 4, List.of(), List.of());
		// (Andy, 2026-12-07) the Reactor Implant: put one in, your own or another's
		ClassTrees.add(TinkerPerks.IMPLANT, tinkerer, 1, 3, 15, 3, 4, List.of(), List.of());
		// (Dege's implant picks, 2026-12-13) Steady Nerves: more brass parts before gear fever
		ClassTrees.add(com.jaymoskingdoms.tinker.ImplantFitting.NERVES, tinkerer, 2, 2, 16, 5, 3, List.of(TinkerPerks.IMPLANT), List.of());
		// patch 8: the extras
		ClassTrees.add(WarExtras.CLOCK, tinkerer, 1, 2, 8, 1, 3, List.of(), List.of(WarExtras.SCRAP));
		ClassTrees.add(WarExtras.SCRAP, tinkerer, 1, 2, 8, 2, 3, List.of(), List.of(WarExtras.CLOCK));
		// (Mythos c2) Siege Mark: a shell in hand, sneak and the class key marks foes for your mortars
		ClassTrees.add(com.jaymoskingdoms.player.skills.SiegeMark.NODE, tinkerer, 1, 2, 12, 4, 2, List.of(), List.of());
	}
}
