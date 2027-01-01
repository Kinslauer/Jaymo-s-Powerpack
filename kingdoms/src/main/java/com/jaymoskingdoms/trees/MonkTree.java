package com.jaymoskingdoms.trees;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.MONK;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.FaithExtras;
import com.jaymoskingdoms.player.skills.KiArts;
import com.jaymoskingdoms.player.skills.WayOfForce;
import java.util.List;
import java.util.Set;

/**
 * The Monk's way ({@link KiArts}): Deep Breath, Stunning Blow and Deflect, Flurry, Step of the Wind, Open Hand, Iron Body or the
 * Way of Force at 10, Still Mind, and Quivering Palm or Empty Body at the top. The Way of Force (RPG classes patch 4,
 * {@link WayOfForce}; Andy: the Forcemaster "should extend out of monk") sits between the other two and opens its own perks down
 * the tree's free outer columns and the middle below Still Mind: Rushing Fists and Hundred Fists on the left, Stone Fists and
 * Binding Light on the right, Great Palm and Force Sphere under the middle. Catch an Arrow (the class key) is the Monk's from the start;
 * the stunning blow and the wall slide (now Step of the Wind's) are kept by Monks who had them.
 */
final class MonkTree {
	private MonkTree() {
	}

	static void build() {
		Set<PlayerClass> monk = Set.of(MONK);
		ClassTrees.add(KiArts.BREATH, monk, 3, 2, 0, 0, 2, List.of(), List.of());
		ClassTrees.add(KiArts.STUN, monk, 1, 2, 3, 1, 1, List.of(), List.of());
		ClassTrees.add(KiArts.DEFLECT, monk, 1, 2, 3, 1, 3, List.of(), List.of());
		ClassTrees.add(KiArts.FLURRY, monk, 1, 2, 5, 2, 2, List.of(), List.of());
		ClassTrees.add(KiArts.WIND, monk, 1, 2, 8, 3, 2, List.of(), List.of());
		ClassTrees.add(KiArts.OPEN_HAND, monk, 1, 3, 10, 4, 1, List.of(KiArts.FLURRY), List.of(KiArts.IRON_BODY, WayOfForce.FORCE));
		ClassTrees.add(KiArts.IRON_BODY, monk, 1, 3, 10, 4, 3, List.of(), List.of(KiArts.OPEN_HAND, WayOfForce.FORCE));
		ClassTrees.add(WayOfForce.FORCE, monk, 1, 3, 10, 4, 2, List.of(), List.of(KiArts.OPEN_HAND, KiArts.IRON_BODY));
		ClassTrees.add(KiArts.STILL, monk, 1, 2, 15, 5, 2, List.of(), List.of());
		ClassTrees.add(KiArts.QUIVERING, monk, 1, 3, 20, 6, 1, List.of(KiArts.STUN), List.of(KiArts.EMPTY));
		ClassTrees.add(KiArts.EMPTY, monk, 1, 3, 20, 6, 3, List.of(), List.of(KiArts.QUIVERING));
		ClassTrees.kept(MONK, KiArts.STUN, KiArts.WIND);
		// RPG classes patch 4: the Way of Force's road
		ClassTrees.add(WayOfForce.STONE_FISTS, monk, 1, 2, 11, 5, 4, List.of(WayOfForce.FORCE), List.of());
		ClassTrees.add(WayOfForce.RUSHING_FISTS, monk, 1, 2, 12, 5, 0, List.of(WayOfForce.FORCE), List.of());
		ClassTrees.add(WayOfForce.BINDING_LIGHT, monk, 1, 2, 14, 6, 4, List.of(WayOfForce.FORCE), List.of());
		ClassTrees.add(WayOfForce.HUNDRED_FISTS, monk, 1, 2, 16, 6, 0, List.of(WayOfForce.FORCE, KiArts.FLURRY), List.of());
		ClassTrees.add(WayOfForce.GREAT_PALM, monk, 1, 2, 18, 6, 2, List.of(WayOfForce.FORCE), List.of());
		ClassTrees.add(WayOfForce.FORCE_SPHERE, monk, 1, 3, 22, 7, 2, List.of(WayOfForce.GREAT_PALM), List.of());
		// patch 8: the extras
		ClassTrees.add(FaithExtras.LIGHT_STEP, monk, 1, 2, 5, 2, 1, List.of(), List.of());
		ClassTrees.add(FaithExtras.IRON_PALM, monk, 2, 2, 12, 5, 1, List.of(), List.of());
		ClassTrees.add(FaithExtras.FAST_KEY, monk, 1, 2, 18, 5, 3, List.of(), List.of());
	}
}
