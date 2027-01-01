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
 * watch the sky ({@link SkyWatchers}) and the pages kept on them ({@link com.jaymoskingdoms.astronomy.FallPages}), on either side. Without Powers nothing falls and nothing is ever seen.
 */
public final class SkyWord {
	/** The Overworld, as Powers counts the worlds. */
	public static final int HOME = -1;
	/** A day of play (ticks). */
	public static final int DAY = 24000;
	private static final String FROM = "com.jaymospowers.power.zfighter.incursion.SkyWatch";

	/** One that's falling: on which world, what it is, how near (1 seen, 2 closing in, 3 the last day), and how long it has left (ticks of play). */
	public record Fall(int target, int kind, int stage, int left) {
		public boolean home() {
			return this.target == HOME;
		}

		/** {@code far}, {@code closing} or {@code last}. */
		String near() {
			return this.stage >= 3 ? "last" : this.stage == 2 ? "closing" : "far";
		}
	}

	/** One that's over: on which world, how it ended (1 pushed away, 2 broken, 3 it landed), and when (game time). */
	public record Ended(int target, int how, long at) {
	}

	private static @Nullable Map<String, Method> methods;

	private SkyWord() {
	}

	private static synchronized Map<String, Method> methods() {
		if (methods == null) {
			Map<String, Method> found = new HashMap<>();
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					for (Method m : Class.forName(FROM).getMethods()) {
						found.put(m.getName(), m);
					}
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers' watch on the sky isn't there (older Powers?)", e);
				}
			}
			methods = found;
		}
		return methods;
	}

	private static @Nullable Object ask(String name, Object... with) {
		Method m = methods().get(name);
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
	public static boolean ready() {
		return ask("name", HOME) != null;
	}

	/** Every falling world, the soonest first. */
	public static List<Fall> falls(MinecraftServer server) {
		List<Fall> falls = new ArrayList<>();
		if (ask("falls", server) instanceof int[][] rows) {
			for (int[] row : rows) {
				falls.add(new Fall(row[0], row[1], row[2], row[3]));
			}
		}
		return falls;
	}

	/** The last of them to end, the oldest first. */
	public static List<Ended> ended(MinecraftServer server) {
		List<Ended> all = new ArrayList<>();
		if (ask("ended", server) instanceof long[][] rows) {
			for (long[] row : rows) {
				all.add(new Ended((int) row[0], (int) row[2], row[3]));
			}
		}
		return all;
	}

	/** Whether somebody who counts the stars can tell that the next one is on its way. */
	static boolean signs(MinecraftServer server) {
		return ask("signs", server) instanceof Boolean signs && signs;
	}

	/** Whether worlds have begun to come at all: not before somebody has been to another planet. */
	static boolean counting(MinecraftServer server) {
		return ask("counting", server) instanceof Boolean counting && counting;
	}

	/** Whether anybody who knows what to do has come for the one over home: one of the Farwatch, or a patrolman by {@code at}. */
	static boolean helped(MinecraftServer server, net.minecraft.core.BlockPos at) {
		return ask("helped", server, (double) at.getX(), (double) at.getY(), (double) at.getZ()) instanceof Boolean helped && helped;
	}

	/** The Patrol is written to about the one over home, and comes sooner. False with nothing there, or if they have been already. */
	static boolean call(MinecraftServer server) {
		return ask("call", server) instanceof Boolean called && called;
	}

	/** The kinds of falling world {@code player} has stood on, a bit each. */
	static int walked(net.minecraft.server.level.ServerPlayer player) {
		return ask("walked", player) instanceof Integer walked ? walked : 0;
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
	public static Component name(int world) {
		return ask("name", world) instanceof Component name ? name : Component.empty();
	}
}
