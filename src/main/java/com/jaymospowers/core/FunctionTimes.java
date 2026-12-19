package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;

/**
 * Names the datapack functions the server spends its time in. Every function the server runs on its own (the tick tag's,
 * scheduled ones, advancement rewards) is timed from start to end, nested calls included, and every
 * {@link #REPORT_TICKS} server ticks one {@code [functions]} line goes to the log: the share of the tick they took and
 * the {@link #SHOWN} costliest, with their run counts. A spark profile only shows datapack time as one lump (on the
 * Deck's new world, 57 s of 15 minutes), which can't say which pack it is; this answers it from the log alone. It costs
 * two clock reads per function run.
 */
public final class FunctionTimes {
	/** Ticks between reports (5 minutes at 20 a second). */
	static final int REPORT_TICKS = 6000;
	/** Functions named in each report. */
	static final int SHOWN = 12;
	/** No report while functions took less than this many ms over the whole window. */
	static final long QUIET_MS = 100L;

	private static final Object2LongOpenHashMap<Identifier> NANOS = new Object2LongOpenHashMap<>();
	private static final Object2LongOpenHashMap<Identifier> RUNS = new Object2LongOpenHashMap<>();
	/** How deep in timed functions the server thread is: only the outermost run is counted, so nothing counts twice. */
	private static int depth;
	private static int ticks;

	private FunctionTimes() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (++ticks >= REPORT_TICKS) {
				report();
			}
		});
	}

	/** A timed run starts; true when it is the outermost one (the caller then passes its start to {@link #end}). */
	public static boolean begin() {
		return depth++ == 0;
	}

	/** A timed run of {@code id}, begun at {@code start} (nanos), ends. */
	public static void end(Identifier id, boolean outer, long start) {
		depth--;
		if (outer) {
			NANOS.addTo(id, System.nanoTime() - start);
			RUNS.addTo(id, 1L);
		}
	}

	private static void report() {
		long window = ticks * 50L;
		ticks = 0;
		long total = 0L;
		for (long n : NANOS.values()) {
			total += n;
		}
		if (total / 1_000_000L >= QUIET_MS) {
			List<Object2LongMap.Entry<Identifier>> top = new ArrayList<>(NANOS.object2LongEntrySet());
			top.sort((a, b) -> Long.compare(b.getLongValue(), a.getLongValue()));
			StringBuilder line = new StringBuilder();
			line.append(String.format("[functions] %.1f s of datapack functions in the last %d s (%.1f%% of the time):",
				total / 1e9, window / 1000L, 100.0 * total / 1e6 / window));
			for (int i = 0; i < Math.min(SHOWN, top.size()); i++) {
				Object2LongMap.Entry<Identifier> e = top.get(i);
				line.append(String.format(" %s %.2f s (%d runs);", e.getKey(), e.getLongValue() / 1e9, RUNS.getLong(e.getKey())));
			}
			JaymosPowers.LOGGER.info(line.toString());
		}
		NANOS.clear();
		RUNS.clear();
	}
}
