package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * What Jaymo's Powers' {@code incursion.SkyWatch} says can be seen of the falling worlds from home, asked for by name: for those who
 * watch the sky ({@link SkyWatchers}). Without Powers nothing falls and nothing is ever seen.
 */
final class SkyWord {
	/** The Overworld, as Powers counts the worlds. */
	static final int HOME = -1;
	/** A day of play (ticks). */
	static final int DAY = 24000;
	private static final String FROM = "com.jaymospowers.power.zfighter.incursion.SkyWatch";

	/** One that's falling: on which world, what it is, how near (1 seen, 2 closing in, 3 the last day), and how long it has left (ticks of play). */
	record Fall(int target, int kind, int stage, int left) {
		boolean home() {
			return this.target == HOME;
		}

		/** {@code far}, {@code closing} or {@code last}. */
		String near() {
			return this.stage >= 3 ? "last" : this.stage == 2 ? "closing" : "far";
		}
	}

	private static final Map<String, Method> METHODS = new HashMap<>();
	private static boolean looked;

	private SkyWord() {
	}

	private static @Nullable Object ask(String name, Object... with) {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					for (Method m : Class.forName(FROM).getMethods()) {
						METHODS.put(m.getName(), m);
					}
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' watch on the sky isn't there (older Powers?)", e);
				}
			}
		}
		Method m = METHODS.get(name);
		if (m == null) {
			return null;
		}
		try {
			return m.invoke(null, with);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't ask Jaymo's Powers about the sky ({})", name, e);
			return null;
		}
	}

	/** Whether there's anything up there to ask about. */
	static boolean ready() {
		return ask("name", HOME) != null;
	}

	/** Every falling world, the soonest first. */
	static List<Fall> falls(MinecraftServer server) {
		List<Fall> falls = new ArrayList<>();
		if (ask("falls", server) instanceof int[][] rows) {
			for (int[] row : rows) {
				falls.add(new Fall(row[0], row[1], row[2], row[3]));
			}
		}
		return falls;
	}

	/** Whether somebody who counts the stars can tell that the next one is on its way. */
	static boolean signs(MinecraftServer server) {
		return ask("signs", server) instanceof Boolean signs && signs;
	}

	/** Whether worlds have begun to come at all: not before somebody has been to another planet. */
	static boolean counting(MinecraftServer server) {
		return ask("counting", server) instanceof Boolean counting && counting;
	}

	/** {the world the humming star has hold of, which day of it}, or null while it has none. */
	static int @Nullable [] star(MinecraftServer server) {
		return ask("star", server) instanceof int[] star && star.length == 2 ? star : null;
	}

	/** Which way each of the far galaxies lies: {a compass point (0 north ... 7 north-west), -1 down, 0 level or 1 up}. */
	static int[][] smudges() {
		return ask("smudges") instanceof int[][] all ? all : new int[0][];
	}

	/** World {@code world}'s name, as it's said in the middle of a sentence. */
	static Component name(int world) {
		return ask("name", world) instanceof Component name ? name : Component.empty();
	}
}
