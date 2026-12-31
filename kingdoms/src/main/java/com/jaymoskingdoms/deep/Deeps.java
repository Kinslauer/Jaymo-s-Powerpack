package com.jaymoskingdoms.deep;

import com.jaymoskingdoms.ChasmTideborn;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.WorldTiers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The deep beasts' types and their rising (Andy, 2026-11-25, from Rim: giant sea beasts "on a schedule, and every attack is a
 * bit worse than the last"). On every {@link #EVERY}th dusk ({@link #RISING_AT}) the Abyssal Chasm rises: for each player in
 * it, beasts come up out of the dark water {@link #COME_MIN} to {@link #COME_MAX} blocks off. The {@link #tier} is the number
 * of risings so far, capped at {@link #MAX_TIER}: it is read off the day, so nothing is saved and every rising is a little
 * worse: more beasts ({@link #count}) and, from {@link DeepSpecies#fromTier}, bigger kinds. Nothing comes while no one is in
 * the chasm, and leaving it alone costs nothing: the beasts keep to their lairs ({@link DeepBeast}).
 * <p>Andy (2026-12-05): the kaiju rise "starting in dread from the abyssal caves underwater". Nothing rises round a player
 * below world tier {@link WorldTiers.Tier#DREAD}, and each player's rising tier is the number of risings they have been
 * through ({@link #RISINGS}), not the world's age, so the first one they meet is the smallest kind. They rise out of the
 * future's seas too ({@link #FUTURE}, Jaymo's Powers), where its rigs call the Kaiju Busters down against them.
 */
public final class Deeps {
	// ---- tuning ----
	/** Days between risings, the dusk it happens at (ticks into the day), and the tier past which it gets no worse. */
	static final int EVERY = 3, MAX_TIER = 8;
	static final long RISING_AT = 12500L;
	/** The most beasts one rising brings round one player, and how far off they come up (blocks). */
	static final int MAX_BEASTS = 4, COME_MIN = 32, COME_MAX = 56, TRIES = 24;

	/** Jaymo's Powers' future, where the kaiju rise out of any sea. */
	static final ResourceKey<Level> FUTURE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "future"));
	/** How many risings each player has been through (saved, kept through death). */
	public static final AttachmentType<Integer> RISINGS = AttachmentRegistry.create(JaymosKingdoms.id("deep_risings"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** Alex's Caves is here, so there is an Abyssal Chasm to rise from. */
	private static boolean chasm;

	static final Map<EntityType<?>, DeepSpecies> KINDS = new HashMap<>();
	public static final Map<DeepSpecies, EntityType<DeepBeast>> TYPES = new EnumMap<>(DeepSpecies.class);

	private Deeps() {
	}

	/** Every kind's type, attributes and spawn egg. */
	public static void register() {
		for (DeepSpecies species : DeepSpecies.values()) {
			EntityType<DeepBeast> type = Beasts.type(species.id, EntityType.Builder.<DeepBeast>of(DeepBeast::new, MobCategory.MONSTER)
				.sized(species.width, species.height).clientTrackingRange(16), DeepBeast.createAttributes(species));
			TYPES.put(species, type);
			KINDS.put(type, species);
		}
		ServerTickEvents.END_SERVER_TICK.register(Deeps::tick);
	}

	/** With Alex's Caves: the kaiju rise from its Abyssal Chasm as well as the future's seas. */
	public static void registerRising() {
		chasm = true;
	}

	static DeepSpecies speciesOf(EntityType<?> type) {
		DeepSpecies species = KINDS.get(type);
		return species == null ? DeepSpecies.LANCER : species;
	}

	/** How bad a rising is after {@code risings} of them, as bad as they get at {@link #MAX_TIER}. */
	static int tier(int risings) {
		return Math.min(MAX_TIER, risings);
	}

	/** How many beasts the rising of {@code tier} brings round a player. */
	static int count(int tier) {
		return Math.min(MAX_BEASTS, 1 + tier / 2);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel overworld = server.getLevel(Level.OVERWORLD);
		if (overworld == null) {
			return;
		}
		long clock = overworld.getOverworldClockTime();
		long day = clock / 24000L;
		if (Math.floorMod(clock, 24000L) != RISING_AT || day % EVERY != EVERY - 1) {
			return;
		}
		if (chasm) {
			rising(overworld, false);
		}
		ServerLevel future = server.getLevel(FUTURE);
		if (future != null) {
			rising(future, true);
		}
	}

	/** A rising in {@code level}: round every player of world tier Dread or beyond in the chasm, or (in the future) at sea. */
	private static void rising(ServerLevel level, boolean sea) {
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.isCreative() || WorldTiers.of(player).ordinal() < WorldTiers.Tier.DREAD.ordinal()
				|| !(sea ? nearSea(level, player) : level.getBiome(player.blockPosition()).is(ChasmTideborn.CHASM))) {
				continue;
			}
			int risings = player.getAttachedOrElse(RISINGS, 0);
			int tier = tier(risings);
			player.setAttached(RISINGS, risings + 1);
			// (no words over the bar: a groan from under the water, and whoever's by says what they see)
			level.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.ELDER_GUARDIAN_AMBIENT,
				net.minecraft.sounds.SoundSource.HOSTILE, 1.5F, 0.4F);
			com.jaymoskingdoms.Heard.remark(level, List.of(player), p -> Component.translatable("heard.jaymoskingdoms.deep." + (sea ? "sea" : "chasm")),
				com.jaymoskingdoms.Speech.RED);
			List<DeepSpecies> kinds = new ArrayList<>();
			for (DeepSpecies species : DeepSpecies.values()) {
				if (species.fromTier <= tier) {
					kinds.add(species);
				}
			}
			for (int i = 0; i < count(tier); i++) {
				rise(level, player, kinds.get(random.nextInt(kinds.size())), random, sea);
			}
		}
	}

	/** {@code player} is by the sea: an ocean within {@link #COME_MAX} of them. */
	private static boolean nearSea(ServerLevel level, ServerPlayer player) {
		for (int dx = -COME_MAX; dx <= COME_MAX; dx += 16) {
			for (int dz = -COME_MAX; dz <= COME_MAX; dz += 16) {
				BlockPos at = player.blockPosition().offset(dx, 0, dz);
				if (Loaded.made(level, at) && level.getBiome(at).is(BiomeTags.IS_OCEAN)) {
					return true;
				}
			}
		}
		return false;
	}

	/** One comes up out of the sea because it was called ({@code ShellDeep}): {@code by}'s friend, and fed, for {@code ticks}; null with no sea to come from. */
	public static @Nullable DeepBeast call(ServerLevel level, ServerPlayer by, DeepSpecies species, int ticks) {
		DeepBeast beast = nearSea(level, by) ? rise(level, by, species, level.getRandom(), true) : null;
		if (beast != null) {
			beast.call(by.getUUID(), ticks);
		}
		return beast;
	}

	/** One beast comes up out of the dark water some way off. */
	static @Nullable DeepBeast rise(ServerLevel level, ServerPlayer player, DeepSpecies species, RandomSource random, boolean sea) {
		for (int i = 0; i < TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int distance = COME_MIN + random.nextInt(COME_MAX - COME_MIN + 1);
			double x = player.getX() + Math.cos(angle) * distance, z = player.getZ() + Math.sin(angle) * distance;
			// (at sea it comes up from the sea floor under the surface; in the chasm, about the player's own depth)
			BlockPos at = sea ? BlockPos.containing(x, com.jaymoskingdoms.Stacked.seaLevel(level) - 4 - random.nextInt(6), z)
				: BlockPos.containing(x, player.getY() + random.nextInt(9) - 6, z);
			if (!Loaded.made(level, at) || !level.getFluidState(at).is(FluidTags.WATER)
				|| !(sea ? level.getBiome(at).is(BiomeTags.IS_OCEAN) : level.getBiome(at).is(ChasmTideborn.CHASM))) {
				continue;
			}
			DeepBeast beast = TYPES.get(species).create(level, EntitySpawnReason.EVENT);
			if (beast == null) {
				return null;
			}
			beast.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			if (!level.noCollision(beast)) {
				continue;
			}
			beast.setLair(at);
			level.addFreshEntity(beast);
			// it comes up already hungry; and if it has risen on a town's land the town's bell tolls
			com.jaymoskingdoms.AlarmBells.toll(level, beast);
			return beast;
		}
		return null;
	}
}
