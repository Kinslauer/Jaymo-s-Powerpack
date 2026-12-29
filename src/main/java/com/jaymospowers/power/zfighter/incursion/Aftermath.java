package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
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

/**
 * How the last falling world ended, and who had a hand in it, for the talk about it afterwards: Jaymo's Kingdoms' {@code
 * SkyTalk} asks {@link #word} and {@link #hand} by name. Written by {@link Endings}, kept with the world; the next ending
 * takes its place.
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

	/** Whose blasts cracked it, and how much of the whole each did: the ones who broke it, if it breaks. On the Overworld, while it falls. */
	static final AttachmentType<Map<UUID, Float>> BREAKERS = AttachmentRegistry.create(JaymosPowers.id("incursion_breakers"),
		b -> b.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.FLOAT)));
	/** Less than this much of the breaking isn't held against anyone (share). */
	private static final float A_HAND = 0.05F;

	private Aftermath() {
	}

	/** {@code by} did {@code share} of the breaking of it (whoever broke its heart: all of it). */
	static void breaks(MinecraftServer server, UUID by, float share) {
		Map<UUID, Float> next = new HashMap<>(server.overworld().getAttachedOrElse(BREAKERS, Map.of()));
		next.merge(by, share, Float::sum);
		server.overworld().setAttached(BREAKERS, Map.copyOf(next));
	}

	/** How much of the breaking each of {@link #breakers} did. */
	static Map<UUID, Float> breaking(MinecraftServer server) {
		Map<UUID, Float> kept = new HashMap<>(server.overworld().getAttachedOrElse(BREAKERS, Map.of()));
		kept.values().removeIf(share -> share < A_HAND);
		return kept;
	}

	/** Whoever broke it: those who only pushed at it, or fought on it, didn't. */
	static List<UUID> breakers(MinecraftServer server) {
		return List.copyOf(breaking(server).keySet());
	}

	/** {@code state}'s world is done with, {@code how}; {@code hands} did it. */
	static void write(MinecraftServer server, Incursion.State state, int how, Iterable<UUID> hands) {
		List<UUID> kept = new java.util.ArrayList<>();
		hands.forEach(kept::add);
		server.overworld().setAttached(LAST, new Last(state.target(), state.kind(), how, server.overworld().getGameTime(), List.copyOf(kept)));
	}

	/**
	 * (Jaymo's Kingdoms, by name) How the sky stands: {how far on the falling world is (0 none, 1 seen, 2 closing in, 3 the last
	 * day), the world it's falling on, what it is, how many of ours are gone, how the last one ended (0: none has), the world
	 * that one fell on, what it was, how long ago (ticks), whether the
	 * lands have joined (1), how long the falling one has left (ticks of play), how many steps faster they come than at first
	 * ({@link Pace}), and whether the Gatekeeper is dead and they come all the same, the Cradle's brake not being held (1)}. The worlds are pod destinations, the Overworld -1.
	 */
	public static int[] word(MinecraftServer server) {
		Incursion.State s = Incursion.state(server);
		int stage = !s.on() ? 0 : s.near() >= Upfall.Stage.FOLK.from() ? 3 : s.closing() ? 2 : 1;
		Last last = server.overworld().getAttached(LAST);
		int lost = Integer.bitCount(LostWorlds.all(server));
		int joined = com.jaymospowers.power.zfighter.pangaea.Pangaea.joined() ? 1 : 0;
		int left = s.on() ? (int) (s.gap() / Incursion.PACE) : 0, step = Pace.count(server).step();
		int gone = Orchestrator.gone(server) && !com.jaymospowers.power.zfighter.farshore.ShoreCradle.stayed(server) ? 1 : 0;
		if (last == null) {
			return new int[] {stage, s.target(), s.kind(), lost, 0, Incursion.NONE, 0, 0, joined, left, step, gone};
		}
		long since = Math.clamp(server.overworld().getGameTime() - last.at(), 0L, (long) Integer.MAX_VALUE);
		return new int[] {stage, s.target(), s.kind(), lost, last.how(), last.target(), last.kind(), (int) since, joined, left, step, gone};
	}

	/** Whether the last one to end struck the Overworld: the lands join three days after. */
	public static boolean struck(MinecraftServer server) {
		Last last = server.overworld().getAttached(LAST);
		return last != null && last.how() == LANDED && last.target() == com.jaymospowers.power.zfighter.SpaceFlight.HOME;
	}

	/** Whether the last one to end was the Wroth. */
	public static boolean wroth(MinecraftServer server) {
		Last last = server.overworld().getAttached(LAST);
		return last != null && last.kind() == Incursion.Kind.WROTH.ordinal();
	}

	/** (Jaymo's Kingdoms, by name) Whether {@code player} had a hand in how the last one ended. */
	public static boolean hand(MinecraftServer server, UUID player) {
		Last last = server.overworld().getAttached(LAST);
		return last != null && last.hands().contains(player);
	}
}
