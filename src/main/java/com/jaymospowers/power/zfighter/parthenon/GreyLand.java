package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.wroth.WrothLand;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/**
 * The land under the {@link Parthenon} with the heat gone out of it. The longer it holds a world the more of that world's ground is
 * {@link #SPENT}, in patches that spread till they meet, with no plants on it and no leaves over it; lava goes cold. Only the open
 * ground is touched: nothing built, nothing planted in rows, and nothing within {@link #ROOM} blocks of either. What was there is kept on its chunk
 * ({@link #DRAINED}), so when the Parthenon lets go, or is stopped, it all grows back over {@link #BACK_DAYS} days just as it was.
 * <p>
 * It costs little: a chunk is brought up to date only as somebody comes near it, one a tick for each player at most, in {@link #STEPS} steps.
 */
public final class GreyLand {
	// ---- tuning ----
	/** The whole draining goes in this many steps. */
	static final int STEPS = 40;
	/** How long the land takes to grow back from all grey (days of play). */
	static final int BACK_DAYS = 4;
	/** How far round a player the land is kept up to date (chunks), and how many chunks are looked at for one to do each tick. */
	private static final int REACH = 9, LOOKS = 40;
	/** How near something built the ground is left alone (blocks), and how far down from the top of a column its ground is looked for. */
	static final int ROOM = 2;
	private static final int DEEP = 24;
	/** Under a roof of rock: from and down to where cave floors are looked for, how much open air makes one, and how many a column may have. */
	private static final int CAVE_TOP = 110, CAVE_LOW = 28, CAVE_AIR = 3, FLOORS = 3;
	/** The patches: how far across they are (blocks), and how ragged (0-1). */
	private static final double PATCH = 11.0, RAGGED = 0.22;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private static final Codec<int[]> INTS = Codec.INT_STREAM.xmap(s -> s.toArray(), a -> IntStream.of(a));

	/** On a chunk: how many of the steps have been taken on it, and what was where: the kinds of block, then a place in the chunk ({@link #pack}) and a kind's number for each. */
	record Drained(int step, List<BlockState> kinds, int[] was) {
		static final Drained NONE = new Drained(0, List.of(), new int[0]);
		static final Codec<Drained> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("step", 0).forGetter(Drained::step),
			BlockState.CODEC.listOf().optionalFieldOf("kinds", List.of()).forGetter(Drained::kinds),
			INTS.optionalFieldOf("was", new int[0]).forGetter(Drained::was)).apply(i, Drained::new));
	}

	static final AttachmentType<Drained> DRAINED = AttachmentRegistry.create(JaymosPowers.id("parthenon_drained"), b -> b.persistent(Drained.CODEC));

	/** How grey a world still is after the Parthenon has gone from it (0-1), going down. */
	record Fading(int world, float left) {
		static final Codec<Fading> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("world").forGetter(Fading::world),
			Codec.FLOAT.fieldOf("left").forGetter(Fading::left)).apply(i, Fading::new));
	}

	/** On the Overworld: the worlds growing back. */
	static final AttachmentType<List<Fading>> FADING = AttachmentRegistry.create(JaymosPowers.id("parthenon_fading"), b -> b.persistent(Fading.CODEC.listOf()));

	/** Ground with no heat left in it. */
	public static Block SPENT;

	/** The chunks round a player, nearest first. */
	private static final int[][] ROUND = round();
	/** For each player: the chunk they were in, and how far through {@link #ROUND} we are. */
	private static final Map<UUID, int[]> LOOKING = new HashMap<>();

	private GreyLand() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("spent_ground"));
		SPENT = Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(0.7F)
			.sound(SoundType.GRAVEL).setId(key)));
		ResourceKey<Item> item = ResourceKey.create(Registries.ITEM, JaymosPowers.id("spent_ground"));
		Item block = Registry.register(BuiltInRegistries.ITEM, item, new BlockItem(SPENT, new Item.Properties().setId(item).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.accept(block));
	}

	static void forget() {
		LOOKING.clear();
	}

	private static int[][] round() {
		List<int[]> all = new ArrayList<>();
		for (int x = -REACH; x <= REACH; x++) {
			for (int z = -REACH; z <= REACH; z++) {
				all.add(new int[] {x, z});
			}
		}
		all.sort(java.util.Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
		return all.toArray(new int[0][]);
	}

	// ---------------------------------------------------------------- how grey

	/** How grey {@code world} should be now (0-1). */
	static float share(MinecraftServer server, Parthenon.Star star, int world) {
		float share = star.world() == world ? star.drained() : 0.0F;
		for (Fading fading : server.overworld().getAttachedOrElse(FADING, List.of())) {
			share = fading.world == world ? Math.max(share, fading.left) : share;
		}
		return share;
	}

	/** The Parthenon goes from its world: what it has drained begins to grow back. */
	static void leave(MinecraftServer server, Parthenon.Star star) {
		float share = share(server, star, star.world());
		List<Fading> all = new ArrayList<>(server.overworld().getAttachedOrElse(FADING, List.of()));
		all.removeIf(f -> f.world == star.world());
		if (share > 0.0F) {
			all.add(new Fading(star.world(), share));
		}
		server.overworld().setAttached(FADING, List.copyOf(all));
	}

	/** {@code ticks} of play on: the worlds it has gone from are that much greener. */
	static void count(MinecraftServer server, int ticks) {
		List<Fading> all = server.overworld().getAttachedOrElse(FADING, List.of());
		if (all.isEmpty()) {
			return;
		}
		float back = ticks / (float) (BACK_DAYS * Parthenon.DAY);
		server.overworld().setAttached(FADING, all.stream().map(f -> new Fading(f.world, f.left - back)).filter(f -> f.left > 0.0F).toList());
	}

	/** An operator's: every world is as it was, as far as anyone is near to see. */
	static void green(MinecraftServer server) {
		server.overworld().removeAttached(FADING);
	}

	/** The steps taken by the time a world is {@code share} grey. */
	static int step(float share) {
		return Mth.ceil(Mth.clamp(share, 0.0F, 1.0F) * STEPS);
	}

	/** The step at which the ground at (x, z) goes grey (1 to {@link #STEPS}): near ones go together, so it spreads in patches. */
	static int goes(int x, int z) {
		double broad = Mth.clamp((value(x / PATCH, z / PATCH, 71) * 0.7 + value(x / PATCH * 2.3, z / PATCH * 2.3, 72) * 0.3 - 0.5) * 1.6 + 0.5, 0.0, 1.0);
		double at = broad * (1.0 - RAGGED) + lattice(x, z, 73) * RAGGED;
		return Mth.clamp(1 + (int) (at * STEPS), 1, STEPS);
	}

	private static double value(double x, double z, int seed) {
		int x0 = Mth.floor(x), z0 = Mth.floor(z);
		double fx = x - x0, fz = z - z0;
		fx = fx * fx * (3.0 - 2.0 * fx);
		fz = fz * fz * (3.0 - 2.0 * fz);
		return Mth.lerp(fz, Mth.lerp(fx, lattice(x0, z0, seed), lattice(x0 + 1, z0, seed)), Mth.lerp(fx, lattice(x0, z0 + 1, seed), lattice(x0 + 1, z0 + 1, seed)));
	}

	private static double lattice(int x, int z, int seed) {
		int h = x * 374761393 + z * 668265263 + seed * 1442695041;
		h = (h ^ h >>> 13) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65536.0;
	}

	// ---------------------------------------------------------------- keeping it up to date

	static void tick(MinecraftServer server, Parthenon.Star star) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			int world = ZFighterSpace.indexOf(level.dimension());
			if (world == ZFighterSpace.HOME_INDEX || java.util.Arrays.stream(Parthenon.WORLDS).noneMatch(w -> w == world)) {
				LOOKING.remove(player.getUUID());
				continue;
			}
			int step = step(share(server, star, world)), cx = player.chunkPosition().x(), cz = player.chunkPosition().z();
			int[] at = LOOKING.computeIfAbsent(player.getUUID(), id -> new int[] {cx, cz, 0});
			if (at[0] != cx || at[1] != cz) {
				at[0] = cx;
				at[1] = cz;
				at[2] = 0;
			}
			for (int i = 0; i < LOOKS; i++) {
				int[] off = ROUND[at[2]];
				at[2] = (at[2] + 1) % ROUND.length;
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx + off[0], cz + off[1]);
				if (chunk != null && chunk.getAttachedOrElse(DRAINED, Drained.NONE).step != step) {
					bring(level, chunk, step);
					break;
				}
			}
		}
		LOOKING.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}

	private static int pack(int x, int y, int z) {
		return x & 15 | (z & 15) << 4 | y + 2048 << 8;
	}

	/** Brings {@code chunk} to {@code step}: more of it goes grey, or some of it comes back. */
	static void bring(ServerLevel level, LevelChunk chunk, int step) {
		Drained drained = chunk.getAttachedOrElse(DRAINED, Drained.NONE);
		int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
		List<BlockState> kinds = new ArrayList<>(drained.kinds);
		IntArrayList was = new IntArrayList(drained.was);
		if (step > drained.step) {
			for (int i = 0; i < 256; i++) {
				int x = x0 + (i & 15), z = z0 + (i >> 4), goes = goes(x, z);
				if (goes > drained.step && goes <= step) {
					drain(level, chunk, x, z, kinds, was);
				}
			}
		} else {
			// (from the last back: the ground before what stood on it)
			IntArrayList stays = new IntArrayList();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int i = was.size() - 2; i >= 0; i -= 2) {
				int place = was.getInt(i), x = x0 + (place & 15), z = z0 + (place >> 4 & 15);
				if (goes(x, z) <= step) {
					stays.add(was.getInt(i + 1));
					stays.add(place);
					continue;
				}
				BlockState before = kinds.get(was.getInt(i + 1));
				at.set(x, (place >>> 8) - 2048, z);
				if (level.getBlockState(at) == after(before)) {
					level.setBlock(at, before, FLAGS);
				}
			}
			was.clear();
			for (int i = stays.size() - 1; i >= 0; i--) {
				was.add(stays.getInt(i));
			}
		}
		if (step == 0) {
			chunk.removeAttached(DRAINED);
		} else {
			chunk.setAttached(DRAINED, new Drained(step, was.isEmpty() ? List.of() : List.copyOf(kinds), was.toIntArray()));
		}
		chunk.markUnsaved();
	}

	/** The column at (x, z) goes grey: its plants and leaves, then its ground; or under a roof of rock, its cave floors. */
	private static void drain(ServerLevel level, LevelChunk chunk, int x, int z, List<BlockState> kinds, IntArrayList was) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		if (level.dimensionType().hasCeiling()) {
			int open = 0, floors = 0;
			for (int y = CAVE_TOP; y > CAVE_LOW && floors < FLOORS; y--) {
				BlockState state = chunk.getBlockState(at.set(x, y, z));
				if (state.isAir()) {
					open++;
					continue;
				}
				if (open >= CAVE_AIR) {
					column(level, chunk, x, y, z, kinds, was);
					floors++;
				}
				open = 0;
			}
			return;
		}
		column(level, chunk, x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), z, kinds, was);
	}

	/** Down from {@code top}, through what grows, to the ground, unless something's built there. */
	private static void column(ServerLevel level, LevelChunk chunk, int x, int top, int z, List<BlockState> kinds, IntArrayList was) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int from = was.size();
		for (int y = top; y > top - DEEP && y > level.getMinY(); y--) {
			BlockState state = chunk.getBlockState(at.set(x, y, z));
			if (state.isAir()) {
				continue;
			}
			BlockState after = after(state);
			if (after == null || builtBy(level, chunk, at)) {
				break;
			}
			int kind = kinds.indexOf(state);
			if (kind < 0) {
				kind = kinds.size();
				kinds.add(state);
			}
			was.add(pack(x, y, z));
			was.add(kind);
			if (!after.isAir()) {
				break;
			}
		}
		for (int i = from; i < was.size(); i += 2) {
			at.set(x, (was.getInt(i) >>> 8) - 2048, z);
			level.setBlock(at, after(kinds.get(was.getInt(i + 1))), FLAGS);
		}
	}

	/** What {@code state} is with the heat gone out of it: air for what grows, {@link #SPENT} for open ground, rock for lava; null for what it can't touch. */
	static @Nullable BlockState after(BlockState state) {
		if (state.is(Blocks.LAVA)) {
			return Blocks.BASALT.defaultBlockState();
		}
		if (!state.getFluidState().isEmpty() || state.hasBlockEntity() || built(state)) {
			return null;
		}
		if (state.is(BlockTags.LEAVES)) {
			return state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT) ? null : Blocks.AIR.defaultBlockState();
		}
		if (state.getBlock() instanceof VegetationBlock || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS) || state.is(Blocks.CACTUS) || state.canBeReplaced()) {
			return Blocks.AIR.defaultBlockState();
		}
		return WrothLand.earth(state) || state.is(Blocks.SNOW_BLOCK) || state.is(BlockTags.NYLIUM) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(Blocks.SOUL_SAND)
			|| state.is(Blocks.SOUL_SOIL) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.MOSS_BLOCK) ? SPENT.defaultBlockState() : null;
	}

	/** Whether {@code state} is something people make or tend. */
	private static boolean built(BlockState state) {
		return state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.WALLS) || state.is(BlockTags.FENCES)
			|| state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.BEDS) || state.is(BlockTags.WOOL)
			|| state.is(BlockTags.WOOL_CARPETS) || state.is(BlockTags.RAILS) || state.is(BlockTags.STONE_BRICKS) || state.is(BlockTags.CROPS) || state.is(BlockTags.CAMPFIRES)
			|| state.is(BlockTags.BANNERS) || state.is(BlockTags.ALL_SIGNS) || state.is(BlockTags.CANDLES) || state.is(BlockTags.IMPERMEABLE) || state.is(BlockTags.BUTTONS)
			|| state.is(BlockTags.PRESSURE_PLATES) || state.is(BlockTags.FLOWER_POTS) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.TORCH)
			|| state.is(Blocks.WALL_TORCH) || state.is(Blocks.LANTERN) || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.BRICKS)
			|| state.is(Blocks.HAY_BLOCK) || state.is(Blocks.SEA_LANTERN) || state.is(Blocks.SHROOMLIGHT);
	}

	/** Whether something's built within {@link #ROOM} blocks of {@code at}, or {@code at} itself was put there by a player. */
	private static boolean builtBy(ServerLevel level, LevelChunk chunk, BlockPos at) {
		if (KingdomsCompat.call("Placed", "any", new Class<?>[] {ServerLevel.class, BlockPos.class}, false, level, at.immutable()) instanceof Boolean placed && placed) {
			return true;
		}
		BlockPos.MutableBlockPos by = new BlockPos.MutableBlockPos();
		for (int x = -ROOM; x <= ROOM; x++) {
			for (int z = -ROOM; z <= ROOM; z++) {
				int bx = at.getX() + x, bz = at.getZ() + z;
				LevelChunk of = bx >> 4 == chunk.getPos().x() && bz >> 4 == chunk.getPos().z() ? chunk : level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
				for (int y = -1; of != null && y <= ROOM + 1; y++) {
					BlockState state = of.getBlockState(by.set(bx, at.getY() + y, bz));
					if (state.hasBlockEntity() || !state.isAir() && built(state)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Whether {@code level} at {@code pos} is ground the Parthenon has drained. */
	public static boolean spent(Level level, BlockPos pos) {
		return level.getBlockState(pos).is(SPENT);
	}
}
