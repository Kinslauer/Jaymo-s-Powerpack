package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.mojang.serialization.Codec;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Wroth}'s land: our Overworld's own, burnt the first time each chunk of it is seen. Near the middle the grass is ash
 * and scorched earth, the woods are black trunks with nothing on them, and the towns stand with holes burnt in them. Farther off
 * everything that stood is gone, down to the bare grey ground. A few chunks a tick, seeded by where they are.
 * <p>
 * It's dried up too (Andy's pick, 2026-12-26: "everything else dried up"): its rivers, lakes and seas are beds of cracked mud to
 * walk across, with bones and wrecks lying in them ({@link #drain}, as the land's made, off the server's own thread). The only
 * water left is far down in the rock.
 */
public final class WrothLand {
	// ---- tuning ----
	private static final int CHUNKS_PER_TICK = 2;
	/** How far down from the top of a column it's looked over, and how much ground is burnt through (blocks). */
	private static final int DEEP = 48, GROUND = 3;
	/** Of what will burn in a town: the share that's gone; of open ground: the share still on fire, and the dead bushes. */
	private static final float HOLES = 0.22F, FIRES = 0.004F, BUSHES = 0.012F;
	/** Water below this height is left where it is: the last there is. */
	static final int LAST_WATER = 0;
	/** One dry bed in so many chunks has bones in it, if at least this many of the chunk's columns were under water. */
	private static final int BONES = 14, BED = 200;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME, JaymosPowers.id("wroth"));
	/** On a chunk that's been burnt. */
	public static final AttachmentType<Boolean> BURNT = AttachmentRegistry.create(JaymosPowers.id("wroth_burnt"), b -> b.persistent(Codec.BOOL));

	/** On a chunk whose grass has gone to ash too (those burnt before 2026-12-26 kept theirs). */
	public static final AttachmentType<Boolean> ASHED = AttachmentRegistry.create(JaymosPowers.id("wroth_ashed"), b -> b.persistent(Codec.BOOL));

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
		if (!chunk.getAttachedOrElse(ASHED, false) && QUEUED.add(chunk.getPos())) {
			QUEUE.add(chunk.getPos());
		}
	}

	/** Whether the chunk at {@code pos} is loaded but still waits its turn to burn. */
	public static boolean waiting(ChunkPos pos) {
		return QUEUED.contains(pos);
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
		int[] land = Stacked.own(level);
		for (int i = 0; i < CHUNKS_PER_TICK && !QUEUE.isEmpty(); i++) {
			ChunkPos pos = QUEUE.poll();
			QUEUED.remove(pos);
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk != null && chunk.getAttachedOrElse(BURNT, false) && !chunk.getAttachedOrElse(ASHED, false)) {
				grass(level, chunk, land, Wroth.stands(server, pos.getMiddleBlockX(), pos.getMiddleBlockZ()));
			} else if (chunk != null && !chunk.getAttachedOrElse(BURNT, false)) {
				WrothHolds.found(level, chunk);
				burn(level, chunk, land, Wroth.stands(server, pos.getMiddleBlockX(), pos.getMiddleBlockZ()));
				Holder<Biome> biome = level.registryAccess().lookupOrThrow(Registries.BIOME).get(BIOME).orElse(null);
				if (biome != null) {
					// (its own land's: the realms over and under it keep theirs)
					int low = QuartPos.fromBlock(land[0]), high = QuartPos.fromBlock(land[1]);
					chunk.fillBiomesFromNoise((x, y, z) -> y >= low && y < high ? biome : chunk.getNoiseBiome(x, y, z));
					level.getChunkSource().chunkMap.resendBiomesForChunks(List.of(chunk));
				}
			}
		}
	}

	/** Empties a chunk being made of its water, and lays the mud of a dry bed where the water stood on the ground. */
	public static void drain(ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		// (what stood under the open sky: the beds)
		int[] beds = new int[256];
		int wet = 0;
		for (int i = 0; i < 256; i++) {
			int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4), y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) + 1;
			boolean under = false;
			for (; y > LAST_WATER; y--) {
				BlockState state = chunk.getBlockState(at.set(x, y, z));
				if (water(state)) {
					under = true;
				} else if (!state.isAir()) {
					break;
				}
			}
			beds[i] = under && y > LAST_WATER ? y : Integer.MIN_VALUE;
			wet += under ? 1 : 0;
		}
		empty(chunk, chunk.getMaxY() + 1, (spot, dry) -> chunk.setBlockState(spot, dry, 0));
		if (wet == 0) {
			return;
		}
		RandomSource random = RandomSource.create(pos.pack() * 31L + 0x445259L);
		for (int i = 0; i < 256; i++) {
			if (beds[i] != Integer.MIN_VALUE) {
				int x = pos.getMinBlockX() + (i & 15), z = pos.getMinBlockZ() + (i >> 4);
				BlockState bed = bed(x, z, random);
				if (bed != null) {
					chunk.setBlockState(at.set(x, beds[i], z), bed, 0);
				}
			}
		}
		if (wet >= BED && random.nextInt(BONES) == 0) {
			bones(chunk, beds, random);
		}
	}

	/** Every block of water in {@code chunk} above {@link #LAST_WATER} and under {@code top}, and what it's to be without. */
	private static void empty(ChunkAccess chunk, int top, java.util.function.BiConsumer<BlockPos, BlockState> set) {
		LevelChunkSection[] sections = chunk.getSections();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < sections.length; i++) {
			int low = chunk.getMinY() + i * 16;
			if (low < LAST_WATER || low >= top || sections[i].hasOnlyAir() || !sections[i].maybeHas(s -> s.getFluidState().is(FluidTags.WATER))) {
				continue;
			}
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState state = sections[i].getBlockState(x, y, z);
						if (state.getFluidState().is(FluidTags.WATER)) {
							set.accept(at.set(chunk.getPos().getMinBlockX() + x, low + y, chunk.getPos().getMinBlockZ() + z), dry(state));
						}
					}
				}
			}
		}
	}

	private static boolean water(BlockState state) {
		return state.getFluidState().is(FluidTags.WATER) && state.canBeReplaced();
	}

	/** {@code state} with no water in it: what only lives in water is gone. */
	static BlockState dry(BlockState state) {
		if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
			return state.setValue(BlockStateProperties.WATERLOGGED, false);
		}
		return Blocks.AIR.defaultBlockState();
	}

	/** What the bed of dried water is at (x, z), in patches a few blocks across (null: left as it was). */
	private static @Nullable BlockState bed(int x, int z, RandomSource random) {
		double patch = Math.sin(x * 0.21 + Math.sin(z * 0.13) * 2.0) + Math.sin(z * 0.19 + Math.sin(x * 0.11) * 2.0);
		int roll = random.nextInt(10);
		if (patch > 1.1) {
			return roll < 7 ? Blocks.CALCITE.defaultBlockState() : Blocks.PACKED_MUD.defaultBlockState();
		}
		if (patch < -1.2) {
			return null;
		}
		return (roll < 7 ? Blocks.PACKED_MUD : roll < 9 ? Blocks.COARSE_DIRT : Blocks.CLAY).defaultBlockState();
	}

	/** Something big died here when the water went: its spine and its ribs, along the chunk's middle. */
	private static void bones(ChunkAccess chunk, int[] beds, RandomSource random) {
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ(), side = 5 + random.nextInt(6);
		boolean along = random.nextBoolean();
		BlockState spine = Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, along ? Direction.Axis.X : Direction.Axis.Z);
		BlockState rib = Blocks.BONE_BLOCK.defaultBlockState();
		for (int i = 2; i < 14; i++) {
			int bed = beds[along ? side * 16 + i : i * 16 + side];
			if (bed == Integer.MIN_VALUE) {
				continue;
			}
			put(chunk, x0, z0, along, i, side, bed + 1, spine);
			if (i % 3 == 0 && i > 3) {
				int high = i > 9 ? 2 : 3;
				for (int s = -1; s <= 1; s += 2) {
					for (int up = 1; up <= high; up++) {
						// (some have fallen)
						if (random.nextInt(6) != 0) {
							put(chunk, x0, z0, along, i, side + s * (up == high ? 1 : 2), bed + up, rib);
						}
					}
				}
			}
		}
	}

	private static void put(ChunkAccess chunk, int x0, int z0, boolean along, int i, int side, int y, BlockState state) {
		BlockPos at = new BlockPos(x0 + (along ? i : side), y, z0 + (along ? side : i));
		if (chunk.getBlockState(at).isAir()) {
			chunk.setBlockState(at, state, 0);
		}
	}

	/** The height of the top block of the Wroth's own {@code land} at (x, z) of {@code chunk}, whatever hangs in the realms over it. */
	private static int top(LevelChunk chunk, int x, int z, int[] land) {
		int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		if (top < land[1]) {
			return top;
		}
		for (int i = chunk.getSectionIndex(land[1] - 1), least = chunk.getSectionIndex(land[0]); i >= least; i--) {
			LevelChunkSection section = chunk.getSection(i);
			if (section.hasOnlyAir()) {
				continue;
			}
			for (int y = 15; y >= 0; y--) {
				if (!section.getBlockState(x, y, z).isAir()) {
					return SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)) + y;
				}
			}
		}
		return land[0] - 1;
	}

	/** Whether {@code level}, being made, is the Wroth's own land and not a realm stacked over or under it. */
	public static boolean its(WorldGenLevel level) {
		return level.getLevel().dimension() == Wroth.LEVEL && level.dimensionType() == level.registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE).getValue(Wroth.LEVEL.identifier());
	}

	/** Burns {@code chunk}: to ash, or, if nothing {@code stands} out there, to bare ground. */
	static void burn(ServerLevel level, LevelChunk chunk, int[] land, boolean stands) {
		ChunkPos pos = chunk.getPos();
		RandomSource random = RandomSource.create(pos.pack() * 31L + 0x57524FL);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		// (what springs and sunken buildings have put back since)
		empty(chunk, land[1], (spot, dry) -> level.setBlock(spot, dry, FLAGS));
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int top = top(chunk, x, z, land), ground = 0;
				for (int y = top; y > top - DEEP && y >= land[0] && ground < GROUND; y--) {
					at.set(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
					BlockState state = level.getBlockState(at);
					if (state.isAir()) {
						continue;
					}
					if (earth(state)) {
						BlockState ash = ground == 0 ? ash(random, stands) : null;
						if (ash != null && soil(state)) {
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
		chunk.setAttached(ASHED, true);
		chunk.markUnsaved();
	}

	/** Only the grass left green on a chunk that was burnt already goes to ash: whatever's been built there since stays as it is. */
	private static void grass(ServerLevel level, LevelChunk chunk, int[] land, boolean stands) {
		ChunkPos pos = chunk.getPos();
		RandomSource random = RandomSource.create(pos.pack() * 31L + 0x475253L);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				at.set(pos.getMinBlockX() + x, top(chunk, x, z, land), pos.getMinBlockZ() + z);
				for (int i = 0; i < DEEP && !level.getBlockState(at).is(BlockTags.GRASS_BLOCKS); i++) {
					at.move(0, -1, 0);
				}
				if (level.getBlockState(at).is(BlockTags.GRASS_BLOCKS)) {
					level.setBlock(at, ash(random, stands), FLAGS);
				}
			}
		}
		chunk.setAttached(ASHED, true);
		chunk.markUnsaved();
	}

	/** Whether {@code state} is the ground itself and not something on it. */
	public static boolean earth(BlockState state) {
		return soil(state) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.TERRACOTTA)
			|| state.is(Blocks.GRAVEL) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.CLAY)
			|| state.is(Blocks.PACKED_MUD) || state.is(Blocks.CALCITE) || !state.getFluidState().isEmpty();
	}

	/** Whether {@code state} is soil, grass or bare: what burns to ash. (Grass is no longer among {@link BlockTags#DIRT}, so it was passed over and stayed green.) */
	static boolean soil(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.GRASS_BLOCKS) || state.is(BlockTags.MUD) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM)
			|| state.is(Blocks.FARMLAND);
	}

	/** What a grassy top has become (null: left as it is). */
	static @Nullable BlockState ash(RandomSource random, boolean stands) {
		int roll = random.nextInt(20);
		if (!stands) {
			return (roll < 9 ? Blocks.TUFF : roll < 14 ? Blocks.GRAVEL : roll < 18 ? Blocks.BASALT : Blocks.BLACKSTONE).defaultBlockState();
		}
		return (roll < 8 ? Blocks.COARSE_DIRT : roll < 12 ? Blocks.SOUL_SOIL : roll < 16 ? Blocks.DIRT : roll < 18 ? Blocks.GRAVEL : Blocks.BASALT).defaultBlockState();
	}

	/** What's become of {@code state}, something that stood on the ground (itself: it came through). */
	static BlockState burnt(BlockState state, RandomSource random, boolean stands) {
		BlockState gone = Blocks.AIR.defaultBlockState();
		if (state.is(Blocks.BONE_BLOCK)) {
			return state;
		}
		if (!stands || state.is(BlockTags.LEAVES)) {
			return gone;
		}
		if (state.is(BlockTags.LOGS) && state.hasProperty(RotatedPillarBlock.AXIS)) {
			return Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
		}
		if (state.hasBlockEntity()) {
			return state;
		}
		boolean plant = state.canBeReplaced() || state.getBlock() instanceof net.minecraft.world.level.block.VegetationBlock || state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS);
		return plant || state.ignitedByLava() && random.nextFloat() < HOLES ? gone : state;
	}
}
