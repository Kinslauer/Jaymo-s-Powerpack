package com.jaymoskingdoms;

import com.jaymoskingdoms.Classes.PlayerClass;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.player.Player;

/**
 * Spell upgrades on the class trees (Andy's Skill Tree picks, the page "skill-tree-picks"; the ideas are Skill Tree's,
 * an All Rights Reserved mod, so nothing of it is copied: every upgrade is our own Spell Engine data, written by
 * {@code tools/gen_spell_upgrades.py} into {@code data/jaymoskingdoms/spell/up_*.json}).
 * <ul>
 * <li>Each RPG Series spell a class casts gets an "Improved" node that needs the spell, and two upgrades that need the
 * Improved node and shut each other (a crossroads, {@link ClassTrees.Node#forks}). Each tier of passives is a pair the
 * same way, one or the other.</li>
 * <li>A node learned hands its spells (Spell Engine passives and modifiers) to Spell Engine with the spells learned,
 * through {@link Learnables#spells}, so they work only for whoever has the node, at a second class's share as any tree
 * perk does ({@link ClassTrees#has}). A respec takes them back with the node.</li>
 * <li>"Upon rolling" in Skill Tree is our dodge (Left Alt): Jaymo's Powers tells Spell Engine of each dodge
 * ({@code SpellEngineCompat}), so the passives that wait on a roll fire on a dodge.</li>
 * </ul>
 * The status effects the upgrades lay are {@link SpellUpgradeEffects}.
 */
public final class SpellUpgrades {
	/** Each upgrade node's key, with the spells it hands to Spell Engine. */
	private static final Map<String, List<String>> SPELLS = new LinkedHashMap<>();

	private SpellUpgrades() {
	}

	/** Puts an upgrade node on the trees of {@code classes}, handing {@code spells} to whoever learns it. */
	public static void node(String key, Set<PlayerClass> classes, int minLevel, int cost, int row, int col, List<String> requires,
		List<String> forks, String... spells) {
		ClassTrees.add(key, classes, 1, cost, minLevel, row, col, requires, forks);
		SPELLS.put(key, List.of(spells));
	}

	/** The upgrade spells {@code player} has learned. */
	static List<String> spells(Player player) {
		ClassTrees.ready();
		List<String> out = new ArrayList<>();
		for (Map.Entry<String, List<String>> e : SPELLS.entrySet()) {
			if (ClassTrees.has(player, e.getKey()) > 0) {
				out.addAll(e.getValue());
			}
		}
		return out;
	}

	/** Whether {@code key} is an upgrade node's key. */
	public static boolean isUpgrade(String key) {
		return SPELLS.containsKey(key);
	}
}
