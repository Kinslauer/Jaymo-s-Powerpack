package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/**
 * Names what a frozen game was doing. A side thread looks in on the game's thread every {@link #SAMPLE_MS} ms; once it
 * has been stuck in one server tick (or, on a client, gone {@link #STALL_MS} ms without a client tick, which is a frame
 * that long) it takes a sample of that thread's stack each time, and when the thread moves on it writes one
 * {@code [stall]} line to the log: how long, and the stacks it was caught in most, mixin handlers included, so the mod at
 * fault is named.
 *
 * <p>Andy's clip of 2026-12-11 froze his game four times in one fight (up to 3.7 s) and the Deck server for 6.4 s as he
 * was carried off, and neither log said why: "Can't keep up" only gives the length. This answers it from the log alone,
 * with nothing to start or upload. It costs nothing while the game runs on time: the side thread reads two numbers.
 */
public final class StallWatch {
	/** A freeze is a tick (server) or a gap between client ticks (client) at least this long (ms). */
	static final long STALL_MS = 1000L;
	/** How often the side thread looks in (ms); a stall's samples are taken at this pace. */
	static final long SAMPLE_MS = 100L;
	/** Samples kept per stall (the rest are counted, not kept), and stack frames shown for each stack written. */
	static final int MAX_SAMPLES = 400, FRAMES = 32, KEY_FRAMES = 14, STACKS_SHOWN = 3;
	/** Stalls written in full each run; past it, one short line each, so a run of freezes can't flood the log. */
	static final int FULL_REPORTS = 40;

	private final String name;
	/** The thread watched; null until it first beats. */
	private volatile Thread thread;
	/** Server: when the tick under way began (nanos), 0 between ticks. Client: when the last client tick ended. */
	private volatile long since;
	/** Counts beats, so the side thread can tell the stall it is sampling has ended. */
	private volatile long beats;

	// side thread only
	private long stallBeats = -1L;
	private long stallStart;
	private int sampled;
	private final List<StackTraceElement[]> samples = new ArrayList<>();
	private int reports;

	private static final List<StallWatch> WATCHES = new ArrayList<>();
	private static Thread watcher;

	private StallWatch(String name) {
		this.name = name;
	}

	/** Server side: every server tick is timed (this side of a dedicated server and of a singleplayer world). */
	public static void register() {
		StallWatch server = new StallWatch("Server thread");
		ServerTickEvents.START_SERVER_TICK.register(s -> server.begin());
		ServerTickEvents.END_SERVER_TICK.register(s -> server.end());
		// (a stopped server's thread is gone: forget it, so a singleplayer world closed mid-tick isn't reported)
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> server.forget());
		watch(server);
	}

	/**
	 * Client side: a watch on the game's own thread, beaten by the caller at each client tick's end. Client ticks come 20 a
	 * second whatever is on screen, paused or not, so a gap of a second is a frame (or a tick) that long.
	 */
	public static Runnable client() {
		StallWatch client = new StallWatch("Render thread");
		watch(client);
		return client::beat;
	}

	private static synchronized void watch(StallWatch watch) {
		WATCHES.add(watch);
		if (watcher == null) {
			watcher = new Thread(StallWatch::run, "Jaymo's stall watch");
			watcher.setDaemon(true);
			watcher.setPriority(Thread.MAX_PRIORITY);
			watcher.start();
		}
	}

	/** Server: a tick begins. */
	private void begin() {
		if (thread == null) {
			thread = Thread.currentThread();
		}
		since = System.nanoTime();
		beats++;
	}

	/** Server: the tick is done; nothing to watch until the next. */
	private void end() {
		since = 0L;
		beats++;
	}

	/** Client: a client tick is done; the next is due within a frame or two. */
	private void beat() {
		if (thread == null) {
			thread = Thread.currentThread();
		}
		since = System.nanoTime();
		beats++;
	}

	private void forget() {
		thread = null;
		since = 0L;
		beats++;
	}

	private static void run() {
		while (true) {
			try {
				Thread.sleep(SAMPLE_MS);
			} catch (InterruptedException e) {
				return;
			}
			List<StallWatch> watches;
			synchronized (StallWatch.class) {
				watches = new ArrayList<>(WATCHES);
			}
			for (StallWatch watch : watches) {
				try {
					watch.look();
				} catch (RuntimeException e) {
					// (never let the watch itself die; a broken look is skipped)
				}
			}
		}
	}

	/** Side thread: sample the watched thread if it is stuck, and write the stall up once it moves on. */
	private void look() {
		long beatsNow = beats;
		if (stallBeats >= 0L && beatsNow != stallBeats) {
			report(System.nanoTime());
		}
		Thread watched = thread;
		long from = since;
		if (watched == null || from == 0L) {
			return;
		}
		long now = System.nanoTime();
		if ((now - from) / 1_000_000L < STALL_MS) {
			return;
		}
		if (stallBeats != beatsNow) {
			stallBeats = beatsNow;
			stallStart = from;
			sampled = 0;
			samples.clear();
		}
		sampled++;
		if (samples.size() < MAX_SAMPLES) {
			samples.add(watched.getStackTrace());
		}
	}

	private void report(long now) {
		long ms = (now - stallStart) / 1_000_000L;
		int count = sampled;
		List<StackTraceElement[]> taken = new ArrayList<>(samples);
		stallBeats = -1L;
		samples.clear();
		sampled = 0;
		if (taken.isEmpty()) {
			return;
		}
		reports++;
		// the same few frames at the top, taken together: where the thread spent the stall
		Map<String, List<StackTraceElement[]>> byPlace = new HashMap<>();
		for (StackTraceElement[] stack : taken) {
			byPlace.computeIfAbsent(key(stack), k -> new ArrayList<>()).add(stack);
		}
		List<Map.Entry<String, List<StackTraceElement[]>>> places = new ArrayList<>(byPlace.entrySet());
		places.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
		if (reports > FULL_REPORTS) {
			JaymosPowers.LOGGER.warn("[stall] {} stuck about {} ms; mostly in {}", name, ms, first(places.get(0).getValue().get(0)));
			return;
		}
		StringBuilder out = new StringBuilder();
		out.append("[stall] ").append(name).append(" stuck about ").append(ms).append(" ms (").append(count)
			.append(" looks, one every ").append(SAMPLE_MS).append(" ms). Where it was:");
		for (int i = 0; i < Math.min(STACKS_SHOWN, places.size()); i++) {
			List<StackTraceElement[]> at = places.get(i).getValue();
			out.append("\n  ").append(at.size()).append(" of ").append(taken.size()).append(" looks:");
			StackTraceElement[] stack = at.get(0);
			for (int f = 0; f < Math.min(FRAMES, stack.length); f++) {
				out.append("\n    at ").append(stack[f]);
			}
			if (stack.length > FRAMES) {
				out.append("\n    ... ").append(stack.length - FRAMES).append(" more");
			}
		}
		JaymosPowers.LOGGER.warn(out.toString());
	}

	private static String key(StackTraceElement[] stack) {
		StringBuilder key = new StringBuilder();
		for (int f = 0; f < Math.min(KEY_FRAMES, stack.length); f++) {
			key.append(stack[f].getClassName()).append('.').append(stack[f].getMethodName()).append(';');
		}
		return key.toString();
	}

	/** The topmost frame outside the JDK: the game's or a mod's own code. */
	private static String first(StackTraceElement[] stack) {
		for (StackTraceElement frame : stack) {
			String cls = frame.getClassName();
			if (!cls.startsWith("java.") && !cls.startsWith("jdk.") && !cls.startsWith("sun.")) {
				return frame.toString();
			}
		}
		return stack.length > 0 ? stack[0].toString() : "?";
	}
}
