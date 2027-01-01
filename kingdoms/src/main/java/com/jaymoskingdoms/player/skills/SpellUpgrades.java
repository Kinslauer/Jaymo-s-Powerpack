package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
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
 * Paladins &amp; Priests' own spells are learned the same way, a node each on the Paladin's and the Cleric's trees
 * ({@link #teacher}). The status effects the upgrades lay are {@link SpellUpgradeEffects}; the upgrades to our own
 * Paladin and Cleric gifts are {@link HolyUpgrades}.
 */
public final class SpellUpgrades {
	/** Each upgrade node's key, with the spells it hands to Spell Engine. */
	private static final Map<String, List<String>> SPELLS = new LinkedHashMap<>();
	/** Another mod's spell (Paladins &amp; Priests') learned on a tree node: the spell's id, with its node's key. */
	private static final Map<String, String> TEACHERS = new java.util.HashMap<>();

	private SpellUpgrades() {
	}

	/** Puts an upgrade node on the trees of {@code classes}, handing {@code spells} to whoever learns it. */
	public static void node(String key, Set<PlayerClass> classes, int minLevel, int cost, int row, int col, List<String> requires,
		List<String> forks, String... spells) {
		ClassTrees.add(key, classes, 1, cost, minLevel, row, col, requires, forks);
		SPELLS.put(key, List.of(spells));
		for (String spell : spells) {
			if (!spell.startsWith(JaymosKingdoms.MOD_ID + ":")) {
				TEACHERS.put(spell, key);
			}
		}
	}

	/** The node that teaches {@code spell} (another mod's, learned on a tree), or null. */
	static @org.jspecify.annotations.Nullable String teacher(String spell) {
		ClassTrees.ready();
		return TEACHERS.get(spell);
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

	/** Every upgrade node's key, in the order they were put on the trees (a trainer teaches the first it can). */
	static List<String> keys() {
		ClassTrees.ready();
		return List.copyOf(SPELLS.keySet());
	}

	/** Whether {@code key} is an upgrade node's key. */
	public static boolean isUpgrade(String key) {
		return SPELLS.containsKey(key);
	}
}
