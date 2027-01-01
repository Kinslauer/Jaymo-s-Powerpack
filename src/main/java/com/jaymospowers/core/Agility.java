package com.jaymospowers.core;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.player.Player;

/**
 * Jaymo's Kingdoms' Agility stat, as Jaymo's Powers' climbs see it: its share of walking speed goes on climbing walls and
 * through leaves, ledge shimmies and climbing over ledges too (Kingdoms' {@code Stats.agility}, by reflection, so Powers
 * never compiles against Kingdoms). Without Kingdoms it changes nothing. Either side: the points are synced to their own
 * player.
 */
public final class Agility {
	private static final Method AGILITY;
	/** Kingdoms' {@code Stats.value(Player, Stat)} and its {@code Stat.AGILITY}: the points themselves (0 to 100). */
	private static final Method VALUE;
	private static final Object AGILITY_STAT;

	static {
		Method agility = null, value = null;
		Object stat = null;
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> stats = Class.forName("com.jaymoskingdoms.player.skills.Stats");
				agility = stats.getMethod("agility", Player.class);
				Class<?> statType = Class.forName("com.jaymoskingdoms.player.skills.Stats$Stat");
				value = stats.getMethod("value", Player.class, statType);
				stat = statType.getField("AGILITY").get(null);
			} catch (ReflectiveOperationException | LinkageError e) {
				value = null;
				stat = null;
			}
		}
		AGILITY = agility;
		VALUE = value;
		AGILITY_STAT = stat;
	}

	private Agility() {
	}

	/** {@code player}'s Agility points (0 to 100, capped by their world tier); 0 without Kingdoms. Either side, as {@link #factor}. */
	public static int points(Player player) {
		if (VALUE == null) {
			return 0;
		}
		try {
			return (int) VALUE.invoke(null, player, AGILITY_STAT);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
		}
	}

	/** What {@code player}'s Agility multiplies a traversal speed by (1 without Kingdoms; 100 points: 1.15). */
	public static double factor(Player player) {
		if (AGILITY == null) {
			return 1.0;
		}
		try {
			return 1.0 + (double) AGILITY.invoke(null, player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 1.0;
		}
	}
}
