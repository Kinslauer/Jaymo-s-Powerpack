package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * How fast they come, and what it has cost (Andy's picks, 2026-12-28: "each collision brings the next one sooner", "faster, but
 * winning slows it again", "stars go out").
 * <ul>
 * <li><b>The wait</b> between two is {@link #LONGEST} days. Each one that lands takes a quarter off it, down to {@link #SHORTEST};
 * each one that's stopped, however it's stopped, gives one such step back.</li>
 * <li><b>With the {@link Orchestrator Gatekeeper} dead</b> it's twice as long.</li>
 * <li><b>One in {@link #SUDDEN}</b> is only seen when it's closing in already; never the first there is.</li>
 * <li><b>One in {@link #PAIRS}</b> isn't alone, once {@link #ALONE} have come: another falls on another of our worlds before it ends.</li>
 * <li><b>Stars go out</b> for every world lost ({@link LostWorlds}) and every world broken with people on it. A world made whole
 * again has its stars back; the broken ones' stay out.</li>
 * </ul>
 */
public final class Pace {
	// ---- tuning ----
	/** The wait between two at its longest and its shortest (days), and what each landing leaves of it. */
	static final int LONGEST = 40, SHORTEST = 10;
	private static final double LEAVES = 0.75;
	/** This many landings and it's as short as it gets. */
	static final int MOST = 5;
	/** With the Gatekeeper dead the wait is this many times as long. */
	static final int WITHOUT_HIM = 2;
	/** One in this many comes with no warning. */
	static final int SUDDEN = 8;
	/** One in this many has a second with it, but never this many of the first. */
	static final int PAIRS = 6, ALONE = 3;
	/** The share of the stars each world takes with it, and the most that ever go. */
	private static final float STARS = 0.1F, MOST_STARS = 0.95F;

	/** How many steps faster than at first, how many have come by themselves, and how many worlds went with their people on them. */
	record Count(int step, int come, int broken) {
		static final Count FIRST = new Count(0, 0, 0);
		static final Codec<Count> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("step", 0).forGetter(Count::step),
			Codec.INT.optionalFieldOf("come", 0).forGetter(Count::come),
			Codec.INT.optionalFieldOf("broken", 0).forGetter(Count::broken)).apply(i, Count::new));
	}

	/** On the Overworld. */
	static final AttachmentType<Count> COUNT = AttachmentRegistry.create(JaymosPowers.id("incursion_pace"), b -> b.persistent(Count.CODEC));

	/** The client's: the share of the stars that are out, as the server last said. */
	private static volatile float dark;

	private Pace() {
	}

	static Count count(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(COUNT, Count.FIRST);
	}

	// ---------------------------------------------------------------- the wait

	/** The days between two, {@code step} steps on. */
	static int wait(int step, boolean gone) {
		int days = Math.max(SHORTEST, (int) Math.round(LONGEST * Math.pow(LEAVES, Mth.clamp(step, 0, MOST))));
		return gone ? days * WITHOUT_HIM : days;
	}

	static int wait(MinecraftServer server) {
		return wait(count(server).step(), Orchestrator.gone(server));
	}

	/** {@code change} is made, and what's left till the next one goes longer or shorter with it. */
	static void changing(MinecraftServer server, Runnable change) {
		int before = wait(server);
		change.run();
		int after = wait(server);
		Integer due = server.overworld().getAttached(Comings.DUE);
		if (due != null && before != after) {
			server.overworld().setAttached(Comings.DUE, (int) ((long) due * after / before));
		}
	}

	static void step(MinecraftServer server, int step) {
		changing(server, () -> {
			Count c = count(server);
			server.overworld().setAttached(COUNT, new Count(Mth.clamp(step, 0, MOST), c.come(), c.broken()));
		});
	}

	/** One was stopped: pushed away, broken or stilled. */
	static void stopped(MinecraftServer server) {
		step(server, count(server).step() - 1);
	}

	/** One landed on {@code target}. */
	static void landed(MinecraftServer server, int target) {
		step(server, count(server).step() + 1);
		if (target == SpaceFlight.HOME) {
			// (the Overworld is never one of the lost, but the world that struck it is gone)
			broken(server);
		}
	}

	// ---------------------------------------------------------------- how it comes

	/** One has come by itself. */
	static void came(MinecraftServer server) {
		Count c = count(server);
		server.overworld().setAttached(COUNT, new Count(c.step(), c.come() + 1, c.broken()));
	}

	/** Whether the next to come is seen only as it's closing in. */
	static boolean sudden(MinecraftServer server, RandomSource random) {
		boolean first = count(server).come() == 0 && !server.overworld().getAttachedOrElse(Orchestrator.SEEN, false);
		return !first && random.nextInt(SUDDEN) == 0;
	}

	/** Whether the one that has just come ({@link #came}) will have a second with it. */
	static boolean two(MinecraftServer server, RandomSource random) {
		return count(server).come() > ALONE && random.nextInt(PAIRS) == 0;
	}

	// ---------------------------------------------------------------- the stars

	/** A world is gone, and its people with it. */
	static void broken(MinecraftServer server) {
		broken(server, count(server).broken() + 1);
	}

	static void broken(MinecraftServer server, int broken) {
		Count c = count(server);
		server.overworld().setAttached(COUNT, new Count(c.step(), c.come(), Math.max(0, broken)));
	}

	/** How many worlds' stars are out. */
	static int out(MinecraftServer server) {
		return Integer.bitCount(LostWorlds.all(server)) + count(server).broken();
	}

	/** The share of the stars that goes with {@code worlds} worlds (0-1). */
	static float dark(int worlds) {
		return Math.min(MOST_STARS, worlds * STARS);
	}

	/** (Client; Jaymo's Kingdoms asks, by name) The share of the stars that are out now (0-1). */
	public static float dark() {
		return dark;
	}

	static void seen(int worlds) {
		dark = dark(worlds);
	}
}
