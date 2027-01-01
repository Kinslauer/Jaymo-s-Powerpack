package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

/**
 * How the last falling world ended, and who had a hand in it, for the talk about it afterwards: Jaymo's Kingdoms' {@code
 * SkyTalk} asks {@link #word} and {@link #hand} by name. Written by {@link Endings}, kept with the world; the next ending
 * takes its place. How the last one over the Overworld ended is kept apart from that ({@link #OURS}): with two falling at once the
 * other may end the day after, and it's ours people talk of and the lands join by.
 */
public final class Aftermath {
	/** How it ended. */
	static final int PUSHED = 1, BROKEN = 2, LANDED = 3;

	/** The world it was falling on, what it was ({@link Incursion.Kind}), how it ended, when (game time), and which players had a hand in that. */
	record Last(int target, int kind, int how, long at, List<UUID> hands) {
		static final Codec<Last> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("target").forGetter(Last::target),
			Codec.INT.optionalFieldOf("kind", 0).forGetter(Last::kind),
			Codec.INT.fieldOf("how").forGetter(Last::how),
			Codec.LONG.fieldOf("at").forGetter(Last::at),
			UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("hands", List.of()).forGetter(Last::hands)).apply(i, Last::new));
	}

	/** On the Overworld. */
	static final AttachmentType<Last> LAST = AttachmentRegistry.create(JaymosPowers.id("incursion_last"), b -> b.persistent(Last.CODEC));

	/** The last to end over the Overworld, on it too: only written since there could be two, so {@link #LAST} may be the older save's. */
	static final AttachmentType<Last> OURS = AttachmentRegistry.create(JaymosPowers.id("incursion_last_ours"), b -> b.persistent(Last.CODEC));
	/** Ours is what's talked of for this long, whatever ends elsewhere (ticks). */
	private static final long TALKED = 12 * 24000L;
	/** Less than this much of the breaking isn't held against anyone (share). */
	private static final float A_HAND = 0.05F;

	/** On the Overworld: the last {@link #KEPT} to end, the oldest first, for whoever keeps a page of each (Jaymo's Kingdoms' {@code FallPages}). */
	static final AttachmentType<List<Last>> ENDED = AttachmentRegistry.create(JaymosPowers.id("incursions_ended"), b -> b.persistent(Last.CODEC.listOf()));
	private static final int KEPT = 32;

	private Aftermath() {
	}

	/** {@code by} did {@code share} of the breaking of the one falling on {@code world} (whoever broke its heart: all of it). */
	static void breaks(MinecraftServer server, int world, UUID by, float share) {
		Falls.change(server, world, f -> f.breaks(by, share));
	}

	/** How much of the breaking each of {@link #breakers} did. */
	static Map<UUID, Float> breaking(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		Map<UUID, Float> kept = new HashMap<>(fall == null ? Map.of() : fall.breaking());
		kept.values().removeIf(share -> share < A_HAND);
		return kept;
	}

	/** Whoever broke it: those who only pushed at it, or fought on it, didn't. */
	static List<UUID> breakers(MinecraftServer server, int world) {
		return List.copyOf(breaking(server, world).keySet());
	}

	/** {@code state}'s world is done with, {@code how}; {@code hands} did it. */
	static void write(MinecraftServer server, Incursion.State state, int how, Iterable<UUID> hands) {
		List<UUID> kept = new java.util.ArrayList<>();
		hands.forEach(kept::add);
		Parley.over(server, state, how);
		Last last = new Last(state.target(), state.kind(), how, server.overworld().getGameTime(), List.copyOf(kept));
		server.overworld().setAttached(LAST, last);
		List<Last> ended = new java.util.ArrayList<>(ended(server));
		ended.add(last);
		server.overworld().setAttached(ENDED, List.copyOf(ended.subList(Math.max(0, ended.size() - KEPT), ended.size())));
		if (last.target() == SpaceFlight.HOME) {
			server.overworld().setAttached(OURS, last);
		}
	}

	/** The last of them to end, the oldest first. */
	static List<Last> ended(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(ENDED, List.of());
	}

	/** The last to end over the Overworld, or null. */
	private static @Nullable Last ours(MinecraftServer server) {
		Last ours = server.overworld().getAttached(OURS), last = server.overworld().getAttached(LAST);
		return ours != null ? ours : last != null && last.target() == SpaceFlight.HOME ? last : null;
	}

	/** The ending people talk of: ours while it's fresh, else the last there was. */
	private static @Nullable Last talked(MinecraftServer server) {
		Last ours = ours(server);
		return ours != null && server.overworld().getGameTime() - ours.at() < TALKED ? ours : server.overworld().getAttached(LAST);
	}

	/**
	 * (Jaymo's Kingdoms, by name) How the sky stands, by the world falling on the Overworld if there is one, else the soonest: {how far on it is (0 none, 1 seen, 2 closing in, 3 the last
	 * day), the world it's falling on, what it is, how many of ours are gone, how the last one ended (0: none has), the world
	 * that one fell on, what it was, how long ago (ticks), whether the
	 * lands have joined (1), how long the falling one has left (ticks of play), how many steps faster they come than at first
	 * ({@link Pace}), and whether the Gatekeeper is dead and they come all the same, the Cradle's brake not being held (1), and how many are falling}. The worlds are pod destinations, the Overworld -1.
	 */
	public static int[] word(MinecraftServer server) {
		Incursion.State ours = Incursion.state(server, SpaceFlight.HOME), s = ours.on() ? ours : Incursion.state(server);
		int many = Falls.all(server).size();
		int stage = !s.on() ? 0 : s.near() >= Upfall.Stage.FOLK.from() ? 3 : s.closing() ? 2 : 1;
		Last last = talked(server);
		int lost = Integer.bitCount(LostWorlds.all(server));
		int joined = com.jaymospowers.power.zfighter.pangaea.Pangaea.joined() ? 1 : 0;
		int left = s.on() ? (int) (s.gap() / Incursion.PACE) : 0, step = Pace.count(server).step();
		int gone = Orchestrator.gone(server) && !com.jaymospowers.power.zfighter.farshore.ShoreCradle.stayed(server) ? 1 : 0;
		int lastOne = LastIncursion.active(server) ? 1 : LastIncursion.won(server) ? 2 : LastIncursion.sealed(server) ? 3 : 0;
		if (last == null) {
			return new int[] {stage, s.target(), s.kind(), lost, 0, Incursion.NONE, 0, 0, joined, left, step, gone, many, lastOne};
		}
		long since = Math.clamp(server.overworld().getGameTime() - last.at(), 0L, (long) Integer.MAX_VALUE);
		return new int[] {stage, s.target(), s.kind(), lost, last.how(), last.target(), last.kind(), (int) since, joined, left, step, gone, many, lastOne};
	}

	/** Whether the last one to end over the Overworld struck it: the lands join three days after. */
	public static boolean struck(MinecraftServer server) {
		Last last = ours(server);
		return last != null && last.how() == LANDED;
	}

	/** Whether the last one to end over the Overworld was the Wroth. */
	public static boolean wroth(MinecraftServer server) {
		Last last = ours(server);
		return last != null && last.kind() == Incursion.Kind.WROTH.ordinal();
	}

	/** (Jaymo's Kingdoms, by name) Whether {@code player} had a hand in how the one that's talked of ended. */
	public static boolean hand(MinecraftServer server, UUID player) {
		Last last = talked(server);
		return last != null && last.hands().contains(player);
	}

	/** (Jaymo's Kingdoms, by name) Whether any player has acted on the world falling on the Overworld. */
	public static boolean acted(MinecraftServer server) {
		Falls.Fall fall = Falls.on(server, SpaceFlight.HOME);
		return fall != null && (!fall.deeds().isEmpty() || fall.lifted() > 0 || fall.talks().deal() != Parley.QUIET);
	}

	/** (Jaymo's Kingdoms, by name) Unit vector toward the world falling on the Overworld in its sky, or null if none falls on it. */
	public static double @Nullable [] skyLook(MinecraftServer server) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		if (!state.on()) {
			return null;
		}
		net.minecraft.world.phys.Vec3 dir = Incursion.sky(state);
		return new double[] {dir.x, dir.y, dir.z};
	}
}
