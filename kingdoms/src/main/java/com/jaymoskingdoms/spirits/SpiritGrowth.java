package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * How a spirit grows (Andy, 2026-12-08, spirit-stands picks g1, g3, g4). Its level and bond stay, but its experience now comes
 * from five deeds, each a growth of its own that gives a small edge as it rises ({@link #rank}):
 * <ul>
 * <li>{@link #STRIKE}, blows it lands and kills: harder blows ({@link #STRIKE_EDGE} a rank);</li>
 * <li>{@link #ARTS}, its arts cast: shorter waits ({@link #ARTS_EDGE});</li>
 * <li>{@link #OUT}, time out with you: a slower drain ({@link #OUT_EDGE});</li>
 * <li>{@link #GUARD}, blows it guards or turns: more blows before its guard breaks ({@link #GUARD_EDGE});</li>
 * <li>{@link #MANA}, mana spent through it: cheaper arts ({@link #MANA_EDGE}).</li>
 * </ul>
 * Each spirit grows by its own nature ({@link #KIND_TIMES}): Grimsby and Varro by blows and kills, the Quiet One by being out at
 * all; Ambrose most by wards that soak and hurts he mends, Thessaly by things fetched, foes read and traps sprung ({@link #nature},
 * {@link #NATURE_TIMES}). It grows without a word on the chat (Andy's rule): a pulse of its colour and a heartbeat, and the
 * spirit's own line at a new level (the Quiet One only pulses).
 */
public final class SpiritGrowth {
	/** The five growths. */
	public static final int STRIKE = 0, ARTS = 1, OUT = 2, GUARD = 3, MANA = 4, COUNT = 5;
	/** By kind (Grimsby, Varro, Ambrose, Thessaly, the Quiet One), the experience each growth's deed gives. */
	static final float[][] KIND_TIMES = {
		{2.0F, 1.0F, 0.5F, 1.0F, 1.0F},
		{2.0F, 1.0F, 0.5F, 1.0F, 1.0F},
		{0.5F, 1.0F, 0.5F, 1.0F, 1.0F},
		{0.5F, 1.0F, 0.5F, 1.0F, 1.0F},
		{0.5F, 0.5F, 3.0F, 0.5F, 0.5F}};
	/** A deed of the spirit's own nature (Ambrose's soaks and mends, Thessaly's fetches, readings and traps) counts this much more. */
	static final float NATURE_TIMES = 2.5F;
	/** Points: a blow landed, a kill, an art cast; a point for this much mana spent and for this many ticks out. */
	static final int BLOW = 1, KILL = 10, CAST = 1;
	static final float MANA_PER_POINT = 10.0F;
	static final int OUT_TICKS_PER_POINT = 300;
	/** The highest rank; rank n needs {@code RANK_POINTS * n * n} points. */
	static final int MAX_RANK = 10, RANK_POINTS = 10;
	/** Each rank's edge: harder blows, shorter waits, slower drain, a guard blow more per this many ranks, cheaper arts. */
	static final float STRIKE_EDGE = 0.015F, ARTS_EDGE = 0.015F, OUT_EDGE = 0.025F, MANA_EDGE = 0.015F;
	static final int GUARD_EDGE = 3;
	/** A clash's score: this much more a rank of the growth that counts there (a3). */
	static final float CLASH_EDGE = 0.03F;
	/** Pulse: the colour ring's size; the heartbeat's volume. */
	static final float RING = 1.4F, BEAT = 0.9F;

	/** The points in each growth; saved and kept through death. */
	public static final AttachmentType<List<Integer>> GROWTH = AttachmentRegistry.create(JaymosKingdoms.id("spirit_growth"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath());

	/** Leftovers towards a point (mana spent, ticks out), by player. */
	private static final Map<UUID, float[]> PART = new HashMap<>();

	private SpiritGrowth() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("spirit growth attachment: {}", GROWTH);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PART.clear());
	}

	static void forget(UUID id) {
		PART.remove(id);
	}

	/** {@code player}'s points in {@code growth}. */
	public static int points(ServerPlayer player, int growth) {
		List<Integer> all = player.getAttached(GROWTH);
		return all == null || growth >= all.size() ? 0 : all.get(growth);
	}

	/** The rank {@code points} make (0 to {@link #MAX_RANK}). */
	static int rankOf(int points) {
		return Math.min(MAX_RANK, (int)Math.floor(Math.sqrt(points / (double)RANK_POINTS)));
	}

	/** {@code player}'s rank in {@code growth}. */
	public static int rank(ServerPlayer player, int growth) {
		return rankOf(points(player, growth));
	}

	/** A new spirit, or none: the growths start again. */
	static void reset(ServerPlayer player) {
		player.removeAttached(GROWTH);
		PART.remove(player.getUUID());
	}

	/** A deed of {@code growth} worth {@code points}. */
	public static void deed(ServerPlayer player, int growth, int points) {
		add(player, growth, points, 1.0F);
	}

	/** A deed of {@code kind}'s own nature: counts {@link #NATURE_TIMES} as much towards its experience when that is their spirit. */
	public static void nature(ServerPlayer player, int kind, int growth, int points) {
		SpiritState state = Spirits.state(player);
		add(player, growth, points, state != null && state.kind() == kind && !Grue.born(state) ? NATURE_TIMES : 1.0F);
	}

	private static void add(ServerPlayer player, int growth, int points, float times) {
		SpiritState state = Spirits.state(player);
		boolean reaper = state == null && ReaperStand.out(player);
		if (state == null && !reaper || points <= 0 || growth < 0 || growth >= COUNT) {
			return;
		}
		List<Integer> all = new ArrayList<>(player.getAttachedOrElse(GROWTH, List.of()));
		while (all.size() < COUNT) {
			all.add(0);
		}
		int before = all.get(growth);
		all.set(growth, before + points);
		player.setAttached(GROWTH, all);
		if (reaper) {
			// (g3, g4) the Reaper has no level: its growths are its edges alone, and it only pulses
			if (rankOf(before + points) > rankOf(before)) {
				pulse(player, -1, false);
			}
			return;
		}
		int kind = Math.clamp(state.kind(), 0, KIND_TIMES.length - 1);
		Spirits.addXp(player, Math.max(1, Math.round(points * KIND_TIMES[kind][growth] * times)));
		if (rankOf(before + points) > rankOf(before)) {
			pulse(player, state.kind(), false);
		}
	}

	/** Mana spent through it: a point of {@link #MANA} each {@link #MANA_PER_POINT}. */
	static void spent(ServerPlayer player, float mana) {
		float[] part = PART.computeIfAbsent(player.getUUID(), id -> new float[2]);
		part[0] += mana;
		int points = (int)(part[0] / MANA_PER_POINT);
		if (points > 0) {
			part[0] -= points * MANA_PER_POINT;
			deed(player, MANA, points);
		}
	}

	/** A second out: a point of {@link #OUT} each {@link #OUT_TICKS_PER_POINT} ticks. */
	static void second(ServerPlayer player) {
		float[] part = PART.computeIfAbsent(player.getUUID(), id -> new float[2]);
		part[1] += 20.0F;
		if (part[1] >= OUT_TICKS_PER_POINT) {
			part[1] -= OUT_TICKS_PER_POINT;
			deed(player, OUT, 1);
		}
	}

	// ---- the edges ---------------------------------------------------------------------------------------------------

	/** Its blows' hurt. */
	static float strikeTimes(ServerPlayer player) {
		return 1.0F + STRIKE_EDGE * rank(player, STRIKE);
	}

	/** Its waits. */
	static float cooldownTimes(ServerPlayer player) {
		return 1.0F - ARTS_EDGE * rank(player, ARTS);
	}

	/** Its drain. */
	static float drainTimes(ServerPlayer player) {
		return 1.0F - OUT_EDGE * rank(player, OUT);
	}

	/** Its arts' price. */
	static float costTimes(ServerPlayer player) {
		return 1.0F - MANA_EDGE * rank(player, MANA);
	}

	/** Blows its guard takes before it breaks. */
	static int guardBlows(ServerPlayer player) {
		SpiritState state = Spirits.state(player);
		// (spirit-stands a1) Ambrose's guard is the best of the six
		int base = state != null && state.kind() == Spirits.AMBROSE ? SpiritStance.AMBROSE_GUARD_BLOWS : SpiritStance.GUARD_BLOWS;
		return base + rank(player, GUARD) / GUARD_EDGE;
	}

	/**
	 * (spirit-stands a3) What {@code e}'s side scores in a clash, times: its striking growth counts ({@link #CLASH_EDGE} a rank),
	 * and Ambrose's guarding growth where the others' striking does. 1 for anyone without a spirit's growth.
	 */
	static float clashTimes(net.minecraft.world.entity.LivingEntity e) {
		if (!(e instanceof ServerPlayer player)) {
			return 1.0F;
		}
		SpiritState state = Spirits.state(player);
		if (state == null) {
			return 1.0F;
		}
		return 1.0F + CLASH_EDGE * rank(player, state.kind() == Spirits.AMBROSE ? GUARD : STRIKE);
	}

	// ---- how you know it grew (g4) -----------------------------------------------------------------------------------

	/**
	 * It grew: a pulse of its colour on your screen and round you, a heartbeat only you hear, and at a new {@code level} its own
	 * line (the Quiet One only pulses).
	 */
	static void pulse(ServerPlayer player, int kind, boolean level) {
		if (!(player.level() instanceof ServerLevel world)) {
			return;
		}
		player.setAttached(Spirits.FLASH, world.getGameTime() * 8L + Spirits.FLASH_GROW);
		Fx.ring(world, player.position().add(0.0, 0.1, 0.0), RING, kind < 0 ? com.jaymoskingdoms.night.undead.Reaper.RED : Spirits.of(kind).color() & 0xFFFFFF);
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT), SoundSource.PLAYERS,
			player.getX(), player.getEyeY(), player.getZ(), BEAT, 1.0F, world.getRandom().nextLong()));
		if (level && kind >= 0 && kind != Spirits.QUIET) {
			SpiritVoice.sayNow(player, kind, "level");
		}
	}
}
