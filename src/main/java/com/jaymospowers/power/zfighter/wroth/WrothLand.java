package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Wroth}'s land: our Overworld's own, burnt the first time each chunk of it is seen. Near the middle the grass is ash
 * and scorched earth, the woods are black trunks with nothing on them, and the towns stand with holes burnt in them. Farther off
 * everything that stood is gone, down to the bare grey ground. A few chunks a tick, seeded by where they are.
 */
final class WrothLand {
	// ---- tuning ----
	private static final int CHUNKS_PER_TICK = 2;
	/** How far down from the top of a column it's looked over, and how much ground is burnt through (blocks). */
	private static final int DEEP = 48, GROUND = 3;
	/** Of what will burn in a town: the share that's gone; of open ground: the share still on fire, and the dead bushes. */
	private static final float HOLES = 0.22F, FIRES = 0.004F, BUSHES = 0.012F;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME, JaymosPowers.id("wroth"));
	/** On a chunk that's been burnt. */
	public static final AttachmentType<Boolean> BURNT = AttachmentRegistry.create(JaymosPowers.id("wroth_burnt"), b -> b.persistent(Codec.BOOL));

	private static final ArrayDeque<ChunkPos> QUEUE = new ArrayDeque<>();
	private static final Set<ChunkPos> QUEUED = new HashSet<>();

	private WrothLand() {
	}

	static void clear() {
		QUEUE.clear();
		QUEUED.clear();
	}

	static void onLoad(ServerLevel level, LevelChunk chunk, boolean generated) {
		if (level.dimension() != Wroth.LEVEL) {
			return;
		}
		if (!chunk.getAttachedOrElse(BURNT, false) && QUEUED.add(chunk.getPos())) {
			QUEUE.add(chunk.getPos());
		}
	}

	static void tick(MinecraftServer server) {
		if (QUEUE.isEmpty()) {
			return;
		}
		ServerLevel level = Wroth.level(server);
		if (level == null) {
			clear();
			return;
		}
		for (int i = 0; i < CHUNKS_PER_TICK && !QUEUE.isEmpty(); i++) {
			ChunkPos pos = QUEUE.poll();
			QUEUED.remove(pos);
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk != null && !chunk.getAttachedOrElse(BURNT, false)) {
				WrothHolds.found(level, chunk);
				burn(level, chunk, Wroth.stands(server, pos.getMiddleBlockX(), pos.getMiddleBlockZ()));
				Holder<Biome> biome = level.registryAccess().lookupOrThrow(Registries.BIOME).get(BIOME).orElse(null);
				if (biome != null) {
					chunk.fillBiomesFromNoise((x, y, z) -> biome);
					level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
				}
			}
		}
	}

	/** Burns {@code chunk}: to ash, or, if nothing {@code stands} out there, to bare ground. */
	static void burn(ServerLevel level, LevelChunk chunk, boolean stands) {
		ChunkPos pos = chunk.getPos();
		RandomSource random = RandomSource.create(pos.pack() * 31L + 0x57524FL);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), ground = 0;
				for (int y = top; y > top - DEEP && y >= level.getMinY() && ground < GROUND; y--) {
					at.set(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
					BlockState state = level.getBlockState(at);
					if (state.isAir()) {
						continue;
					}
					if (earth(state)) {
						BlockState ash = ground == 0 ? ash(random, stands) : null;
						if (ash != null && state.is(BlockTags.DIRT)) {
							level.setBlock(at, ash, FLAGS);
							BlockPos over = at.above();
							if (stands && level.getBlockState(over).isAir()) {
								float roll = random.nextFloat();
								if (roll < FIRES) {
									level.setBlock(at, Blocks.NETHERRACK.defaultBlockState(), FLAGS);
									level.setBlock(over, Blocks.FIRE.defaultBlockState(), FLAGS);
								} else if (roll < FIRES + BUSHES && !ash.is(Blocks.BASALT)) {
									level.setBlock(at, Blocks.COARSE_DIRT.defaultBlockState(), FLAGS);
									level.setBlock(over, Blocks.DEAD_BUSH.defaultBlockState(), FLAGS);
								}
							}
						}
						ground++;
						continue;
					}
					BlockState burnt = burnt(state, random, stands);
					if (burnt != state) {
						level.setBlock(at, burnt, FLAGS);
					}
				}
			}
		}
		chunk.setAttached(BURNT, true);
		chunk.markUnsaved();
	}

	/** Whether {@code state} is the ground itself and not something on it. */
	private static boolean earth(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.TERRACOTTA)
			|| state.is(Blocks.GRAVEL) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.CLAY) || !state.getFluidState().isEmpty();
	}

	/** What a grassy top has become (null: left as it is). */
	private static @Nullable BlockState ash(RandomSource random, boolean stands) {
		int roll = random.nextInt(20);
		if (!stands) {
			return (roll < 9 ? Blocks.TUFF : roll < 14 ? Blocks.GRAVEL : roll < 18 ? Blocks.BASALT : Blocks.BLACKSTONE).defaultBlockState();
		}
		return (roll < 8 ? Blocks.COARSE_DIRT : roll < 12 ? Blocks.SOUL_SOIL : roll < 16 ? Blocks.DIRT : roll < 18 ? Blocks.GRAVEL : Blocks.BASALT).defaultBlockState();
	}

	/** What's become of {@code state}, something that stood on the ground (itself: it came through). */
	static BlockState burnt(BlockState state, RandomSource random, boolean stands) {
		BlockState gone = Blocks.AIR.defaultBlockState();
		if (!stands || state.is(BlockTags.LEAVES)) {
			return gone;
		}
		if (state.is(BlockTags.LOGS) && state.hasProperty(RotatedPillarBlock.AXIS)) {
			return Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
		}
		if (state.hasBlockEntity()) {
			return state;
		}
		boolean plant = state.canBeReplaced() || state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS);
		return plant || state.ignitedByLava() && random.nextFloat() < HOLES ? gone : state;
	}
}
