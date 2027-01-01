package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Names what a frozen game was doing. A side thread looks in on the game's thread every {@link #SAMPLE_MS} ms; once it
 * has gone {@link #STALL_MS} ms without coming round (a server: its main loop, which is the tick and everything done
 * between ticks; a client: a client tick, so a frame that long) it takes a sample of that thread's stack each time, and
 * when the thread moves on it writes one {@code [stall]} line to the log: how long, and the stacks it was caught in most,
 * mixin handlers included, so the mod at fault is named. A stop that goes on is written up while it lasts too
 * ({@link #SPEAK_MS}), so a server killed in the middle of one has still said where it was.
 *
 * <p>The server is watched by its main loop and not by the tick events: console and RCON commands, chunk work and packets
 * run between ticks, and two stops of over three minutes in a crew run (a {@code /fill} sent over RCON) went unseen
 * because only the tick itself was timed.
 *
 * <p>Andy's clip of 2026-12-11 froze his game four times in one fight (up to 3.7 s) and the Deck server for 6.4 s as he
 * was carried off, and neither log said why: "Can't keep up" only gives the length. This answers it from the log alone,
 * with nothing to start or upload. It costs nothing while the game runs on time: the side thread reads a number or two.
 */
public final class StallWatch {
	/** A freeze is a turn of the main loop (server) or a gap between client ticks (client) at least this long (ms). */
	static final long STALL_MS = 1000L;
	/** How often the side thread looks in (ms); a stall's samples are taken at this pace. */
	static final long SAMPLE_MS = 100L;
	/**
	 * Samples kept per stall, and stack frames shown for each stack written. A stall long enough to fill them keeps every
	 * other one and samples half as often from there, so what is kept covers the whole of it and not just its start.
	 */
	static final int MAX_SAMPLES = 400, FRAMES = 32, KEY_FRAMES = 14, STACKS_SHOWN = 3;
	/** Stalls written in full each run; past it, one short line each, so a run of freezes can't flood the log. */
	static final int FULL_REPORTS = 40;
	/** A stop this long (ms) is written up while it goes on, and again each time it has lasted twice as long. */
	static final long SPEAK_MS = 10_000L;

	private final String name;
	/** The thread watched; null until it first beats, and once its server stops. */
	private volatile @Nullable Thread thread;
	/** Server: whose main loop is watched (null on a client, and between servers). */
	private volatile @Nullable MinecraftServer server;
	/** Client: counts client ticks. */
	private volatile long beats;

	// side thread only
	private @Nullable Thread seen;
	private long pulse, pulseAt;
	private boolean stalled;
	private int looks, stride = 1;
	private long speakAt;
	private final List<StackTraceElement[]> samples = new ArrayList<>();
	private int reports;

	private static final List<StallWatch> WATCHES = new ArrayList<>();
	private static Thread watcher;

	private StallWatch(String name) {
		this.name = name;
	}

	/** Server side: the main loop is watched from the server's start to its stop (a dedicated server and a singleplayer world). */
	public static void register() {
		StallWatch watch = new StallWatch("Server thread");
		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			watch.server = s;
			watch.thread = s.getRunningThread();
		});
		// (a server that is stopping saves everything in one go and its loop is over: that is no stall)
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> watch.forget());
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> watch.forget());
		watch(watch);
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

	/** Client: a client tick is done; the next is due within a frame or two. */
	private void beat() {
		if (thread == null) {
			thread = Thread.currentThread();
		}
		beats++;
	}

	private void forget() {
		thread = null;
		server = null;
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

	/** Side thread: sample the watched thread if it is stuck, say so if it stays stuck, and write the stall up once it moves on. */
	private void look() {
		long now = System.nanoTime();
		Thread watched = thread;
		MinecraftServer main = server;
		// (the main loop sets the time its next tick is due each time round, also while paused, empty or sprinting)
		long pulseNow = main != null ? main.getNextTickTime() : beats;
		if (watched != seen || pulseNow != pulse) {
			if (stalled) {
				report(now);
			}
			seen = watched;
			pulse = pulseNow;
			pulseAt = now;
			return;
		}
		if (watched == null) {
			return;
		}
		long stuck = now - pulseAt;
		// (a tick rate turned right down: waiting for a tick that isn't due yet is no stall)
		long late = main != null ? Math.min(stuck, Util.getNanos() - pulseNow) : stuck;
		if (late / 1_000_000L < STALL_MS) {
			return;
		}
		if (!stalled) {
			stalled = true;
			looks = 0;
			stride = 1;
			speakAt = SPEAK_MS;
			samples.clear();
		}
		if (looks++ % stride == 0) {
			samples.add(watched.getStackTrace());
			if (samples.size() >= MAX_SAMPLES) {
				thin();
			}
		}
		long ms = stuck / 1_000_000L;
		if (ms >= speakAt) {
			speakAt = ms * 2;
			speak(ms);
		}
	}

	/** Keeps every other sample, and takes half as many from here on. */
	private void thin() {
		List<StackTraceElement[]> kept = new ArrayList<>();
		for (int i = 0; i < samples.size(); i += 2) {
			kept.add(samples.get(i));
		}
		samples.clear();
		samples.addAll(kept);
		stride *= 2;
		looks = 0;
	}

	/** One line (and, until the full reports run out, its stack) while the thread is still stuck. */
	private void speak(long ms) {
		List<Map.Entry<String, List<StackTraceElement[]>>> places = places(samples);
		if (places.isEmpty()) {
			return;
		}
		StackTraceElement[] most = places.get(0).getValue().get(0);
		if (reports >= FULL_REPORTS) {
			JaymosPowers.LOGGER.warn("[stall] {} still stuck after {} ms; mostly in {}", name, ms, first(most));
			return;
		}
		StringBuilder out = new StringBuilder();
		out.append("[stall] ").append(name).append(" still stuck after ").append(ms).append(" ms. Where it has been most:");
		frames(out, most);
		JaymosPowers.LOGGER.warn(out.toString());
	}

	private void report(long now) {
		long ms = (now - pulseAt) / 1_000_000L;
		List<StackTraceElement[]> taken = new ArrayList<>(samples);
		long every = SAMPLE_MS * stride;
		stalled = false;
		samples.clear();
		if (taken.isEmpty()) {
			return;
		}
		reports++;
		List<Map.Entry<String, List<StackTraceElement[]>>> places = places(taken);
		if (reports > FULL_REPORTS) {
			JaymosPowers.LOGGER.warn("[stall] {} stuck about {} ms; mostly in {}", name, ms, first(places.get(0).getValue().get(0)));
			return;
		}
		StringBuilder out = new StringBuilder();
		out.append("[stall] ").append(name).append(" stuck about ").append(ms).append(" ms (").append(taken.size())
			.append(" looks, one every ").append(every).append(" ms). Where it was:");
		for (int i = 0; i < Math.min(STACKS_SHOWN, places.size()); i++) {
			List<StackTraceElement[]> at = places.get(i).getValue();
			out.append("\n  ").append(at.size()).append(" of ").append(taken.size()).append(" looks:");
			frames(out, at.get(0));
		}
		JaymosPowers.LOGGER.warn(out.toString());
	}

	/** The samples by the same few frames at the top, taken together, most first: where the thread spent the stall. */
	private static List<Map.Entry<String, List<StackTraceElement[]>>> places(List<StackTraceElement[]> taken) {
		Map<String, List<StackTraceElement[]>> byPlace = new HashMap<>();
		for (StackTraceElement[] stack : taken) {
			byPlace.computeIfAbsent(key(stack), k -> new ArrayList<>()).add(stack);
		}
		List<Map.Entry<String, List<StackTraceElement[]>>> places = new ArrayList<>(byPlace.entrySet());
		places.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
		return places;
	}

	private static void frames(StringBuilder out, StackTraceElement[] stack) {
		for (int f = 0; f < Math.min(FRAMES, stack.length); f++) {
			out.append("\n    at ").append(stack[f]);
		}
		if (stack.length > FRAMES) {
			out.append("\n    ... ").append(stack.length - FRAMES).append(" more");
		}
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
