package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.power.zfighter.ZFighterTraining;
import com.jaymospowers.tinkering.Tinkering;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * How a falling world ends when it's beaten ({@link Blows}): pushed back into the dark, its people alive, or broken, which
 * rains star metal on the world it was falling on and, if it was a living one, is killing everyone on it (Andy's pick). Broken only once it
 * fills the sky, big pieces of it come down too ({@link #comesDown}). The
 * prize goes to whoever fought it, shared by what each did, as at a siege: training for a Z Fighter or experience for anyone
 * else, and coin. A living world's people are on whoever broke it, and on nobody who only pushed.
 */
public final class Endings {
	// ---- tuning ----
	/** The prize to share: TP, or levels, and coin (emeralds' worth). Whoever did anything gets this share of it at least. */
	static final int TP = 2400, LEVELS = 40, EMERALDS = 160;
	static final float LEAST_SHARE = 0.1F;
	/** On your life: for its people saved, for a dead world stopped, and for a living one broken. All of it only for a share this big. */
	private static final float SAVED = 12.0F, STOPPED = 6.0F, KILLED = -40.0F, WHOLE_SHARE = 0.25F;
	/** The star metal that falls: for how long (ticks), one every so many, so far round a player (blocks) and from so high. */
	private static final int RAIN_TICKS = 2400, RAIN_EVERY = 60, RAIN_FROM = 45;
	private static final double RAIN_NEAR = 8.0, RAIN_ROUND = 40.0;

	/** Server → client: it's over, pushed away or {@code broken} (with what it struck, if it landed), as it stood. */
	public record Over(Incursion.State state, boolean broken) implements CustomPacketPayload {
		public static final Type<Over> TYPE = new Type<>(JaymosPowers.id("incursion_over"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Over> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				Incursion.State.STREAM.encode(buf, p.state);
				buf.writeBoolean(p.broken);
			},
			buf -> new Over(Incursion.State.STREAM.decode(buf), buf.readBoolean()));

		@Override
		public Type<Over> type() {
			return TYPE;
		}
	}

	/** Broken from this near on (how much of its way it has come), it fills the sky, and what's left of it comes down on the Overworld. */
	static final float FILLS_THE_SKY = 0.9F;

	/** The worlds star metal is falling on, and for how much longer (ticks). A world left before it's done has had its rain. */
	private static final Map<Integer, Integer> RAINS = new HashMap<>();

	private Endings() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Over.TYPE, Over.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Endings::rain);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RAINS.clear());
	}

	/** Back out into the dark it came from. */
	static void pushedAway(MinecraftServer server, Incursion.State state) {
		Map<UUID, Float> deeds = Falls.deeds(server, state.target());
		Answer.over(server, state.target(), false, !deeds.isEmpty(), true);
		Aftermath.write(server, state, Aftermath.PUSHED, deeds.keySet());
		com.jaymospowers.power.zfighter.others.DoorThings.spared(server, state, deeds.keySet());
		boolean living = state.what() == Incursion.Kind.LIVING, stripped = state.what() == Incursion.Kind.STRIPPED;
		Pace.stopped(server);
		if (LastIncursion.active(server, state.target())) {
			LastIncursion.markWon(server);
		}
		String line = living ? "message.jaymospowers.incursion.pushed" : stripped ? "message.jaymospowers.incursion.pushed_stripped" : "message.jaymospowers.incursion.pushed_dead";
		over(server, state, false, deeds, deeds, living ? SAVED : STOPPED, line);
	}

	/** In pieces. */
	static void broken(MinecraftServer server, Incursion.State state) {
		Map<UUID, Float> deeds = Falls.deeds(server, state.target());
		Answer.over(server, state.target(), false, !deeds.isEmpty(), false);
		Aftermath.write(server, state, Aftermath.BROKEN, Aftermath.breakers(server, state.target()));
		boolean living = state.what() == Incursion.Kind.LIVING, stripped = state.what() == Incursion.Kind.STRIPPED;
		Pace.stopped(server);
		if (living) {
			Survivor.broken(server, state);
			Pace.broken(server);
		}
		if (LastIncursion.active(server, state.target())) {
			LastIncursion.markWon(server);
		}
		String line = living ? "message.jaymospowers.incursion.broken" : stripped ? "message.jaymospowers.incursion.broken_stripped" : "message.jaymospowers.incursion.broken_dead";
		over(server, state, true, deeds, living ? Aftermath.breaking(server, state.target()) : deeds, living ? KILLED * Ferry.left(server, state.target()) : STOPPED, line);
		HeartShard.drop(server, deeds.keySet());
		RAINS.put(state.target(), RAIN_TICKS);
		comesDown(server, state);
	}

	/** How late {@code state} was broken: 0 as it began to fill the sky, 1 as it touched, and less than nothing before that. */
	static float late(Incursion.State state) {
		return (state.near() - FILLS_THE_SKY) / (1.0F - FILLS_THE_SKY);
	}

	/** Broken late over the Overworld, it comes down in pieces big enough to crater a town (Jaymo's Kingdoms, {@code disasters.Wreckage}). */
	private static void comesDown(MinecraftServer server, Incursion.State state) {
		float late = late(state);
		if (state.target() == SpaceFlight.HOME && late >= 0.0F) {
			KingdomsCompat.call("disasters.Wreckage", "broke", new Class<?>[] {MinecraftServer.class, float.class}, null, server, late);
		}
	}

	/**
	 * (Jaymo's Kingdoms, by name) A hard ruler breaks the living world falling on the Overworld: our world is saved, star metal
	 * rains down and its stars go out, while no player pays karma or is blamed for it.
	 */
	public static boolean rulerBreaks(MinecraftServer server) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		if (!state.on() || state.what() != Incursion.Kind.LIVING) {
			return false;
		}
		Map<UUID, Float> deeds = Falls.deeds(server, state.target());
		Answer.over(server, state.target(), false, !deeds.isEmpty(), false);
		Aftermath.write(server, state, Aftermath.BROKEN, List.of());
		Pace.stopped(server);
		Pace.broken(server);
		if (LastIncursion.active(server, SpaceFlight.HOME)) {
			LastIncursion.markWon(server);
		}
		over(server, state, true, deeds, Map.of(), 0.0F, "message.jaymospowers.incursion.broken_ruler");
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!deeds.containsKey(player.getUUID()) && (player.level().dimension() == SpaceFlight.DEEP_SPACE || player.level() == Incursion.level(server, state.target()))) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.broken_ruler"));
			}
		}
		RAINS.put(state.target(), RAIN_TICKS);
		comesDown(server, state);
		return true;
	}

	/** It landed. Both are broken, and nobody has earned anything. */
	static void struck(MinecraftServer server, Incursion.State state) {
		Answer.over(server, state.target(), true, true, false);
		Aftermath.write(server, state, Aftermath.LANDED, Falls.deeds(server, state.target()).keySet());
		if (LastIncursion.active(server, state.target())) {
			LastIncursion.markLost(server);
		}
		LostWorlds.strike(server, state.target());
		com.jaymospowers.power.zfighter.farwatch.hold.HoldFile.lost(server);
		Pace.landed(server, state.target());
		Incursion.word(server, state.target(), java.util.Arrays.stream(com.jaymospowers.power.zfighter.farshore.ShoreWorld.values()).allMatch(w -> LostWorlds.is(server, w.dest())) ? "dark" : "lost");
		com.jaymospowers.power.zfighter.wroth.WrothWorlds.over(server, state.target(), true, state.what() == Incursion.Kind.WROTH);
		over(server, state, true, Map.of(), Map.of(), 0.0F, "");
		Impact.struck(state);
	}

	/** It's over. The prize is shared by {@code deeds}; {@code karma} weighs on those in {@code judged}, by their share of it. */
	private static void over(MinecraftServer server, Incursion.State state, boolean broken, Map<UUID, Float> deeds, Map<UUID, Float> judged, float karma, String line) {
		Incursion.end(server, state.target());
		server.overworld().setAttached(Orchestrator.SEEN, true);
		Upfall.over(state, broken);
		Over told = new Over(state, broken);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, told);
			ServerLevel level = player.level();
			if (level.dimension() == SpaceFlight.DEEP_SPACE || level == Incursion.level(server, state.target())) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), broken ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.WARDEN_SONIC_BOOM,
					SoundSource.AMBIENT, 4.0F, 0.5F);
			}
		}
		float all = 0.0F;
		for (float share : deeds.values()) {
			all += share;
		}
		if (all <= 0.0F) {
			return;
		}
		for (Map.Entry<UUID, Float> deed : deeds.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(deed.getKey());
			if (player == null || deed.getValue() <= 0.0F) {
				continue;
			}
			float share = Math.max(LEAST_SHARE, deed.getValue() / all);
			com.jaymospowers.power.zfighter.farwatch.hold.HoldFile.saved(player);
			float weighs = weighs(judged, deed.getKey());
			if (weighs > 0.0F) {
				Karma.add(player, karma * weighs);
			}
			long coin = KingdomsMoney.worth(Math.round(EMERALDS * share));
			KingdomsMoney.pay(player, coin);
			if (Powers.has(player, ZFighterPower.INSTANCE)) {
				ZFighterTraining.grant(player, Math.round(TP * share));
			} else {
				player.giveExperienceLevels(Math.max(1, Math.round(LEVELS * share)));
			}
			player.sendOverlayMessage(Component.translatable(line));
			if (com.jaymospowers.power.zfighter.farshore.ShoreWorld.is(state.target())) {
				com.jaymospowers.power.zfighter.farshore.town.ShoreFolkTalk.saved(player);
			}
		}
	}

	/** How much of what was done is on {@code who} (0-1), by their share of {@code judged}: all of it from {@link #WHOLE_SHARE} up, none if they're not in it. */
	static float weighs(Map<UUID, Float> judged, UUID who) {
		float all = 0.0F, own = judged.getOrDefault(who, 0.0F);
		for (float share : judged.values()) {
			all += share;
		}
		return own <= 0.0F ? 0.0F : Math.min(1.0F, Math.max(LEAST_SHARE, own / all) / WHOLE_SHARE);
	}

	private static void rain(MinecraftServer server) {
		if (RAINS.isEmpty()) {
			return;
		}
		RAINS.replaceAll((world, left) -> left - 1);
		RAINS.forEach((world, left) -> {
			ServerLevel level = left % RAIN_EVERY == 0 ? Incursion.level(server, world) : null;
			if (level != null) {
				rain(level);
			}
		});
		RAINS.values().removeIf(left -> left <= 0);
	}

	/** Star metal out of the sky, round everyone on a world that was saved. */
	private static void rain(ServerLevel level) {
		RandomSource random = level.getRandom();
		for (ServerPlayer player : List.copyOf(level.players())) {
			if (player.isSpectator() || !level.canSeeSky(player.blockPosition())) {
				continue;
			}
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), RAIN_NEAR, RAIN_ROUND);
			int x = Mth.floor(player.getX() + Math.cos(a) * r), z = Mth.floor(player.getZ() + Math.sin(a) * r);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1.0;
			ItemEntity metal = new ItemEntity(level, x + 0.5, y, z + 0.5, new ItemStack(Tinkering.STAR_METAL_INGOT));
			metal.setGlowingTag(true);
			level.addFreshEntity(metal);
			// the streak it came down in
			for (int up = 0; up < RAIN_FROM; up++) {
				level.sendParticles(up % 3 == 0 ? ParticleTypes.FLAME : ParticleTypes.END_ROD, true, false, x + 0.5 + up * 0.35, y + up, z + 0.5, 1, 0.05, 0.1, 0.05, 0.0);
			}
			level.playSound(null, x + 0.5, y, z + 0.5, SoundEvents.FIREWORK_ROCKET_BLAST_FAR, SoundSource.AMBIENT, 2.0F, 0.6F);
		}
	}
}
