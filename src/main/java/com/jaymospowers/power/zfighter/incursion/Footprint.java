package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.ShoreCradle;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Big powers leave a footprint on the dark between worlds (Andy's pick, 2026-12-28: "Chrono wormholes, World Breaking
 * and World Making would each bring the next incursion a little nearer, and somebody from the Farwatch tells you so").
 * <p>
 * Each big use trims {@link #STEP} ticks (half a day) off the wait until the next incursion ({@link Comings#DUE}), capped
 * at {@link #CAP} ticks (five days) between two incursions so nobody can force one down on everyone. Short wormhole hops
 * in the same world do not count.
 */
public final class Footprint {
	// ---- tuning ----
	private static final int DAY = 24000;
	/** Half a day sooner per big use, five days at most between two incursions, never trimming below one day left. */
	public static final int STEP = DAY / 2, CAP = DAY * 5, FLOOR = DAY;

	public enum Kind {
		WORMHOLE(1), BREAKING(2), MAKING(4);
		final int bit;

		Kind(int bit) {
			this.bit = bit;
		}
	}

	/** Ticks already trimmed since the last incursion began (a patron's hunts count too), and total big uses ever seen on this world. */
	record State(int used, int total) {
		static final State NONE = new State(0, 0);
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("used", 0).forGetter(State::used),
			Codec.INT.optionalFieldOf("total", 0).forGetter(State::total)).apply(i, State::new));
	}

	/** On the Overworld: how much of this wait's cap has been used. */
	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("incursion_footprint"),
		b -> b.persistent(State.CODEC));
	/** On a player: bitmask of {@link Kind} they have used, so the Farwatch knows what to remark on. */
	static final AttachmentType<Integer> LEFT = AttachmentRegistry.create(JaymosPowers.id("incursion_footprint_left"),
		b -> b.persistent(Codec.INT).copyOnDeath());
	/** On a player: whether a Farwatch member has already warned them unprompted. */
	static final AttachmentType<Boolean> WARNED = AttachmentRegistry.create(JaymosPowers.id("incursion_footprint_warned"),
		b -> b.persistent(Codec.BOOL).copyOnDeath());

	private Footprint() {
	}

	static void init() {
		// Ensures attachments are registered on startup.
	}

	/** Records a big power use by {@code player} and nudges the next incursion nearer up to {@link #CAP}. */
	public static int leave(ServerPlayer player, Kind kind) {
		int bits = player.getAttachedOrElse(LEFT, 0) | kind.bit;
		player.setAttached(LEFT, bits);
		return nudge(player.level().getServer(), STEP);
	}

	/**
	 * Brings the next incursion up to {@code ticks} sooner, respecting {@link #CAP} between two incursions and never
	 * pulling the clock below {@link #FLOOR}. Returns the ticks actually trimmed off {@link Comings#DUE}.
	 */
	public static int nudge(MinecraftServer server, int ticks) {
		return nudge(server, ticks, 1);
	}

	/** As {@link #nudge(MinecraftServer, int)} and out of the same cap, for what isn't a big power's doing: the Farwatch has no word on it. */
	static int hasten(MinecraftServer server, int ticks) {
		return nudge(server, ticks, 0);
	}

	private static int nudge(MinecraftServer server, int ticks, int uses) {
		if (ticks <= 0 || ShoreCradle.stayed(server) || LastIncursion.over(server)) {
			return 0;
		}
		ServerLevel home = server.overworld();
		State s = home.getAttachedOrElse(STATE, State.NONE);
		int room = Math.max(0, CAP - s.used());
		Integer due = home.getAttached(Comings.DUE);
		int cut = 0;
		if (due != null && room > 0 && due > FLOOR) {
			int want = Math.min(ticks, room);
			int next = Math.max(FLOOR, due - want);
			cut = due - next;
			if (cut > 0) {
				home.setAttached(Comings.DUE, next);
			}
		}
		home.setAttached(STATE, new State(s.used() + cut, s.total() + uses));
		return cut;
	}

	/** Clears the per-wait cap when a new incursion wait starts; {@code total} stays so the Farwatch remembers. */
	static void reset(MinecraftServer server) {
		ServerLevel home = server.overworld();
		State s = home.getAttached(STATE);
		if (s != null && s.used() != 0) {
			home.setAttached(STATE, new State(0, s.total()));
		}
	}

	/** Ticks trimmed since the last incursion started. */
	public static int used(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.NONE).used();
	}

	/** Whether this wait's footprint cap has been reached. */
	public static boolean atCap(MinecraftServer server) {
		return used(server) >= CAP;
	}

	/** Whether any big power footprint has ever been recorded on this server. */
	public static boolean seen(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.NONE).total() > 0;
	}

	/**
	 * If {@code player} has left a footprint and hasn't been warned by the Farwatch yet, marks them warned and returns
	 * which warning fits ({@code "wormhole"}, {@code "world"}, or {@code "both"}); otherwise null.
	 */
	public static @Nullable String warn(ServerPlayer player) {
		int bits = player.getAttachedOrElse(LEFT, 0);
		// (with the last one over there's no next to bring nearer)
		if (bits == 0 || player.getAttachedOrElse(WARNED, false) || LastIncursion.over(player.level().getServer())) {
			return null;
		}
		player.setAttached(WARNED, true);
		boolean worm = (bits & Kind.WORMHOLE.bit) != 0;
		boolean world = (bits & (Kind.BREAKING.bit | Kind.MAKING.bit)) != 0;
		return worm && world ? "both" : worm ? "wormhole" : "world";
	}
}
