package com.jaymoskingdoms.storm;

import static com.jaymoskingdoms.player.skills.Classes.PlayerClass.MAGE;

import com.jaymoskingdoms.player.skills.ClassTrees;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The storm column's upgrades on the Mage's tree, beside its five spells (column 6): Stormcaller's skill tree (MIT,
 * Drehverschluss), its either/or choices made our crossroads (a rank in one shuts the other).
 * <ul>
 * <li><b>Improved</b> (column 7), one for each spell: Chain Lightning 10% harder, the Nova a block wider, the Strike's
 * blast 4 blocks wide, the Thunderstorm 10% harder, the Elemental 5 seconds longer.</li>
 * <li><b>A crossroads for each spell</b> (columns 8 and 9): Chain Lightning, Long Arc (jumps 4 blocks farther) or
 * Conductive Chain (each hit rolls twice to shock); the Nova, Lingering Shock (stuns half a second longer; Stormcaller's
 * "Thunderclap", renamed as our Stormborn have a Thunderclap of their own) or Quick Discharge (3 seconds less to wait); the
 * Strike, Double Strike (a second bolt) or Charged Ground (the ground it hits stays charged); the Thunderstorm, Static Rain
 * (its hits slow) or Rolling Thunder (every third strike hits twice as hard); the Elemental, Twin Storms (two of them) or
 * Chain Conductor (it casts Chain Lightning too).</li>
 * <li><b>The passives</b> (row 6 and 7): Forked Spark or Galvanic Rush; Eye of the Storm or Storm Ward.</li>
 * <li><b>The roll</b> (row 7): Static Trap or Charged Roll, on Jaymo's Powers' own roll ({@code StormPerks}).</li>
 * <li><b>The staff's own</b> (row 6): Arc Jump (Lightning Bolt jumps once more) or Static Burst (its hits burst round the
 * foe). Only staves cast Lightning Bolt.</li>
 * </ul>
 * Stormcaller's Static Shield wasn't brought over, so its upgrades (Lasting Charge, Arc Retort) aren't here either.
 * <p>
 * Each node holds one Spell Engine spell ({@code data/jaymoskingdoms/spell}): a modifier or a passive, which Spell Engine
 * applies from the learned spells' container whatever is in hand ({@link #spells}). The roll's two have no spell: they are
 * worked from the roll itself. This class touches no Spell Engine class, so the tree is the same with or without it.
 */
public final class StormTree {
	/** A node: its key, the spell it teaches (or null), where it sits, its level and cost, what it needs, what it faces. */
	private record Node(String key, @Nullable String spell, int row, int col, int minLevel, int cost, @Nullable String requires,
		@Nullable String fork) {
	}

	public static final String STATIC_TRAP = "storm_static_trap", CHARGED_ROLL = "storm_charged_roll";
	private static final List<Node> NODES = new ArrayList<>();

	static {
		// each spell's row: its improvement, then its crossroads (spell key, level, improvement, left, right)
		spellRow(1, StormSpells.CHAIN_LIGHTNING, 5, "improved_chain_lightning", "long_arc", "conductive_chain");
		spellRow(2, StormSpells.LIGHTNING_NOVA, 5, "improved_lightning_nova", "lingering_shock", "quick_discharge");
		spellRow(3, StormSpells.LIGHTNING_STRIKE, 9, "improved_lightning_strike", "double_strike", "charged_ground");
		spellRow(4, StormSpells.THUNDERSTORM, 13, "improved_thunderstorm", "static_rain", "rolling_thunder");
		spellRow(5, StormSpells.STORM_ELEMENTAL, 13, "improved_storm_elemental", "twin_storms", "chain_conductor");
		pair(6, 6, 7, "forked_spark", "galvanic_rush", true);
		pair(6, 8, 5, "arc_jump", "static_burst", true);
		pair(7, 6, 11, "eye_of_the_storm", "storm_ward", true);
		pair(7, 8, 9, "static_trap", "charged_roll", false);
	}

	private StormTree() {
	}

	private static void spellRow(int row, String spell, int level, String improved, String left, String right) {
		NODES.add(new Node("storm_" + improved, improved, row, 7, level + 2, 2, spell, null));
		NODES.add(new Node("storm_" + left, left, row, 8, level + 4, 3, spell, "storm_" + right));
		NODES.add(new Node("storm_" + right, right, row, 9, level + 4, 3, spell, "storm_" + left));
	}

	private static void pair(int row, int col, int level, String left, String right, boolean spells) {
		NODES.add(new Node("storm_" + left, spells ? left : null, row, col, level, 3, null, "storm_" + right));
		NODES.add(new Node("storm_" + right, spells ? right : null, row, col + 1, level, 3, null, "storm_" + left));
	}

	/** Puts the nodes on the Mage's tree ({@code trees.MageTree}). */
	public static void build() {
		for (Node n : NODES) {
			ClassTrees.add(n.key(), Set.of(MAGE), 1, n.cost(), n.minLevel(), n.row(), n.col(), n.requires() == null ? List.of() : List.of(n.requires()),
				n.fork() == null ? List.of() : List.of(n.fork()));
		}
	}

	/** The spells ("namespace:path") of the nodes {@code player} has, added to {@code out}. */
	public static void spells(Player player, List<String> out) {
		for (Node n : NODES) {
			if (n.spell() != null && ClassTrees.has(player, n.key()) > 0) {
				out.add(StormSpells.id(n.spell()).toString());
			}
		}
	}
}
