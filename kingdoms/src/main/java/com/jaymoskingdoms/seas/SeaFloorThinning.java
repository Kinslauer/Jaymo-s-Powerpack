package com.jaymoskingdoms.seas;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;

/**
 * About a quarter of the starfish and sea urchins (Andy 2026-12-11, cutting the server's work while sailing: "Fewer
 * starfish, sea urchins, jellyfish and Fish of Thieves fish, for example a quarter of the starfish and urchins"). Re:Animal's
 * starfish and urchins are land animals to the game (the creature category): they never despawn, and in the ocean they
 * are often the only creatures, so a lower spawn weight would change nothing (the spawner picks them anyway). Instead
 * their own spawns are held back, through {@code SeaFloorSpawnMixin}:
 * <ul>
 * <li>With a new chunk, only one chunk in {@link #ONE_IN} keeps its starfish and urchins (the game tries each one at four
 * spots, so a chance per try would let most through; a chunk's lot is fixed by where it lies).</li>
 * <li>The spawner, refilling round players, gets one try in {@link #ONE_IN}, and never puts one down where
 * {@link #MOST} of them (both kinds together) are already within {@link #ACROSS} blocks: the game's creature cap round
 * a player is 10 over 8 chunks round; now it's one within 4 chunks, so a stretch of sea where they once filled it holds
 * about a quarter as many.</li>
 * </ul>
 * Nothing else takes their place on the sea floor: a held-back try is lost, not handed to another animal. Starfish and
 * urchins already out in the world stay.
 */
public final class SeaFloorThinning {
	/** One chunk, or one try, in this many keeps them. */
	static final int ONE_IN = 4;
	/** The most of them the spawner leaves within {@link #ACROSS} blocks of a new one. */
	static final int MOST = 1;
	/**
	 * How far round (blocks) that count reaches across, and up and down: a quarter of the area a player's mob caps reach
	 * (8 chunks), and small enough that the count stays cheap (it runs for every try in the 20-second creature pass).
	 */
	static final int ACROSS = 64, UP = 32;

	private SeaFloorThinning() {
	}

	/** Whether {@code type} is one of the kinds held back. */
	public static boolean thinned(EntityType<?> type) {
		return Kinds.ALL.contains(type);
	}

	/** Whether this spawn of a held-back kind goes ahead ({@code reason} is natural or a new chunk's). */
	public static boolean allow(ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (reason == EntitySpawnReason.CHUNK_GENERATION) {
			long chunk = ((long) (pos.getX() >> 4) << 32) ^ ((pos.getZ() >> 4) & 0xFFFFFFFFL);
			return Math.floorMod(HashCommon.mix(chunk), ONE_IN) == 0;
		}
		if (random.nextInt(ONE_IN) != 0) {
			return false;
		}
		AABB around = new AABB(pos).inflate(ACROSS, UP, ACROSS);
		// one pass over the box for both kinds
		return level.getEntities((Entity) null, around, entity -> Kinds.ALL.contains(entity.getType())).size() < MOST;
	}

	/** The kinds, looked up the first time a spawn asks (the registries are full by then); none without Re:Animal. */
	private static final class Kinds {
		static final List<EntityType<?>> ALL = Stream.of("reanimal:starfish", "reanimal:sea_urchin")
			.map(id -> BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)))
			.flatMap(Optional::stream).toList();
	}
}
