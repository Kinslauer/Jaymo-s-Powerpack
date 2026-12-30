package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.jaymospowers.power.zfighter.wroth.WrothPlan;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * What a lord of the joined land has standing ({@link PangaeaHolds}): a hall, tents round a fire, and a watch post, each of what
 * their own world gave them. Put up out of sight where it can be, a few blocks at a time where somebody's watching.
 */
final class PangaeaCamps {
	/** Blocks placed each time (every five ticks) with a player this near, and with none (blocks). */
	private static final int SLOW = 3, FAST = 90;
	private static final double WATCHED = 40.0;
	/** The most the ground can rise under one thing (blocks), and how many places are tried for it. */
	private static final int SLOPE = 3, TRIES = 40;
	/** How far out a hold reaches (blocks). */
	static final int REACH = 26;
	/** Everything a hold has, in the order it's put up. */
	static final List<String> ALL = List.of("fire", "hall", "tent", "tent", "post", "tent");

	/** What each world builds of: frame, walls, roof slab, roof stair, footing, light, cloth, floor. */
	private record Stuff(String frame, String wall, String slab, String stair, String foot, String light, String cloth, String floor) {
	}

	private static Stuff stuff(World world) {
		return switch (world) {
			case NETHER -> new Stuff("crimson_stem", "nether_bricks", "crimson_slab", "crimson_stairs", "polished_blackstone_bricks", "shroomlight", "red_wool", "crimson_planks");
			case AETHER -> new Stuff("stripped_birch_log", "calcite", "quartz_slab", "quartz_stairs", "smooth_quartz", "sea_lantern", "white_wool", "birch_planks");
			case FELL -> new Stuff("polished_basalt", "deepslate_bricks", "deepslate_tile_slab", "deepslate_tile_stairs", "deepslate_tiles", "pearlescent_froglight", "purple_wool",
				"polished_deepslate");
			case MOON -> new Stuff("polished_diorite", "smooth_stone", "stone_brick_slab", "stone_brick_stairs", "stone_bricks", "sea_lantern", "light_gray_wool", "polished_andesite");
			case RUSTFALL -> new Stuff("stripped_acacia_log", "waxed_exposed_cut_copper", "waxed_oxidized_cut_copper_slab", "waxed_oxidized_cut_copper_stairs", "red_sandstone",
				"ochre_froglight", "orange_wool", "acacia_planks");
			case GLACIA -> new Stuff("stripped_spruce_log", "packed_ice", "spruce_slab", "spruce_stairs", "cobbled_deepslate", "sea_lantern", "light_blue_wool", "spruce_planks");
			case CINDER -> new Stuff("polished_basalt", "polished_blackstone", "blackstone_slab", "blackstone_stairs", "blackstone", "shroomlight", "black_wool", "chiseled_polished_blackstone");
			case VERDANT -> new Stuff("stripped_mangrove_log", "mud_bricks", "mangrove_slab", "mangrove_stairs", "mossy_cobblestone", "verdant_froglight", "green_wool", "mangrove_planks");
			case SOLMERE -> new Stuff("cut_sandstone", "smooth_sandstone", "smooth_sandstone_slab", "smooth_sandstone_stairs", "sandstone", "ochre_froglight", "yellow_wool", "jungle_planks");
			case SPARED_EAST -> new Stuff("polished_andesite", "stone_bricks", "stone_brick_slab", "stone_brick_stairs", "polished_deepslate", "sea_lantern", "blue_wool", "spruce_planks");
			case SPARED_WEST -> new Stuff("stripped_oak_log", "packed_mud", "oak_slab", "oak_stairs", "cobblestone", "ochre_froglight", "brown_wool", "oak_planks");
			// (and nobody of the Far Shore's or the Maw's has a hold)
			case WROTH, OVERWORLD, HALFDAY, FATHOM, TWAIN, CULLET, LONGBONE, WORKS, MAW, PERRITO -> new Stuff("stripped_dark_oak_log", "cobbled_deepslate", "dark_oak_slab", "dark_oak_stairs", "blackstone", "ochre_froglight", "gray_wool",
				"dark_oak_planks");
		};
	}

	/** Half how wide and how deep each is. */
	private static int[] size(String what) {
		return switch (what) {
			case "hall" -> new int[] {5, 7};
			case "tent" -> new int[] {3, 3};
			case "post" -> new int[] {2, 2};
			case "coils" -> new int[] {5, 5};
			default -> new int[] {2, 2};
		};
	}

	/** (For the tests) Every block any of it is made of, for each world: "crimson_stem" and so on. */
	static List<String> blocks() {
		List<String> all = new java.util.ArrayList<>();
		for (World world : World.values()) {
			Stuff s = stuff(world);
			all.addAll(List.of(s.frame, s.wall, s.slab, s.stair, s.foot, s.light, s.cloth, s.cloth.replace("wool", "carpet"), s.floor));
		}
		return all;
	}

	/** By a hold's middle, what's still to be placed there. */
	private static final Map<BlockPos, ArrayDeque<Iterator<Map.Entry<BlockPos, BlockState>>>> JOBS = new HashMap<>();

	private PangaeaCamps() {
	}

	static void clear() {
		JOBS.clear();
	}

	static boolean busy(BlockPos hold) {
		return JOBS.containsKey(hold);
	}

	/** Every five ticks: the next few blocks of every hold's. */
	static void tick(ServerLevel level) {
		for (BlockPos hold : List.copyOf(JOBS.keySet())) {
			ArrayDeque<Iterator<Map.Entry<BlockPos, BlockState>>> jobs = JOBS.get(hold);
			if (!level.isLoaded(hold)) {
				continue;
			}
			Iterator<Map.Entry<BlockPos, BlockState>> job = jobs.peek();
			int left = -1;
			while (job != null && job.hasNext() && left != 0) {
				Map.Entry<BlockPos, BlockState> next = job.next();
				BlockPos at = next.getKey();
				if (!level.isLoaded(at) || level.getBlockState(at) == next.getValue()) {
					continue;
				}
				boolean watched = level.players().stream().anyMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(at, WATCHED));
				if (left < 0) {
					left = watched ? SLOW : FAST;
				}
				level.setBlock(at, next.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);
				if (watched && !next.getValue().isAir()) {
					level.playSound(null, at, next.getValue().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6F, 0.8F);
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, next.getValue()), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 3, 0.25, 0.25, 0.25, 0.02);
				}
				left--;
			}
			if (job == null || !job.hasNext()) {
				jobs.poll();
				if (jobs.isEmpty()) {
					JOBS.remove(hold);
				}
			}
		}
	}

	/** Level ground for {@code what} by {@code middle}, clear of {@code taken} (their middles and half widths); null if there's none that's loaded. */
	static @org.jspecify.annotations.Nullable BlockPos find(ServerLevel level, BlockPos middle, String what, int turn, List<PangaeaHolds.Stands> taken) {
		int[] size = size(what);
		int wide = Math.max(size[0], size[1]);
		for (int i = 0; i < TRIES; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = what.equals("fire") ? i * 0.4 : Mth.lerp(Math.sqrt((i + 1.0) / TRIES), 6.0 + wide, (double) REACH - wide);
			int x = Mth.floor(middle.getX() + Math.cos(a) * r), z = Mth.floor(middle.getZ() + Math.sin(a) * r);
			boolean clear = taken.stream().noneMatch(b -> {
				int[] other = size(b.what());
				return Math.max(Math.abs(b.at().getX() - x), Math.abs(b.at().getZ() - z)) < wide + Math.max(other[0], other[1]) + 2;
			});
			BlockPos at = clear ? spot(level, x, z, size, turn) : null;
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/** Where {@code what} would stand with its middle at (x, z), if all of its ground is bare, dry, loaded and nearly level; else null. */
	private static @org.jspecify.annotations.Nullable BlockPos spot(ServerLevel level, int x, int z, int[] size, int turn) {
		int hx = (turn & 1) == 0 ? size[0] : size[1], hz = (turn & 1) == 0 ? size[1] : size[0], least = Integer.MAX_VALUE, most = Integer.MIN_VALUE, sum = 0, n = 0;
		for (int dx = -hx; dx <= hx; dx++) {
			for (int dz = -hz; dz <= hz; dz++) {
				int y = ground(level, x + dx, z + dz);
				least = Math.min(least, y);
				most = Math.max(most, y);
				if (y == Integer.MIN_VALUE || most - least > SLOPE) {
					return null;
				}
				sum += y;
				n++;
			}
		}
		return new BlockPos(x, Math.round(sum / (float) n), z);
	}

	/** The height to stand at on bare ground at (x, z); {@link Integer#MIN_VALUE} where it isn't loaded, is wet, or has a tree or anything built on it. */
	static int ground(ServerLevel level, int x, int z) {
		if (!level.hasChunk(x >> 4, z >> 4)) {
			return Integer.MIN_VALUE;
		}
		BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
		BlockState state = level.getBlockState(at);
		return state.isCollisionShapeFullBlock(level, at) && level.getFluidState(at).isEmpty() && !state.hasBlockEntity() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)
			&& !state.is(BlockTags.PLANKS) && !state.is(BlockTags.WOOL) ? at.getY() + 1 : Integer.MIN_VALUE;
	}

	/** {@code what} of {@code world}'s starts going up at {@code at}, for the hold round {@code hold}. */
	static void raise(ServerLevel level, BlockPos hold, World world, String what, BlockPos at, int turn) {
		WrothPlan drawn = new WrothPlan();
		Stuff stuff = stuff(world);
		switch (what) {
			case "hall" -> hall(drawn, stuff);
			case "tent" -> tent(drawn, stuff);
			case "post" -> post(drawn, stuff);
			case "coils" -> coils(drawn);
			default -> fire(drawn, stuff, world);
		}
		Map<BlockPos, BlockState> plan = drawn.at(at, Rotation.values()[turn & 3]);
		Map<BlockPos, BlockState> out = new LinkedHashMap<>();
		int[] size = size(what);
		int hx = (turn & 1) == 0 ? size[0] : size[1], hz = (turn & 1) == 0 ? size[1] : size[0];
		BlockState foot = WrothPlan.state(stuff.foot), air = WrothPlan.state("air");
		for (int x = -hx; x <= hx; x++) {
			for (int z = -hz; z <= hz; z++) {
				for (int y = -1; y >= -4; y--) {
					BlockPos under = at.offset(x, y, z);
					if (!plan.containsKey(under) && level.getBlockState(under).canBeReplaced()) {
						out.put(under, foot);
					}
				}
				for (int y = 0; y <= 4; y++) {
					BlockPos in = at.offset(x, y, z);
					if (!plan.containsKey(in) && !level.getBlockState(in).isAir()) {
						out.put(in, air);
					}
				}
			}
		}
		out.putAll(plan);
		JOBS.computeIfAbsent(hold, k -> new ArrayDeque<>()).add(out.entrySet().iterator());
	}

	// ---------------------------------------------------------------- what each looks like

	private static void fire(WrothPlan p, Stuff s, World world) {
		p.put(0, -1, 0, s.foot).put(0, 0, 0, world == World.NETHER || world == World.WROTH || world == World.FELL ? "soul_campfire[lit=true]" : "campfire[lit=true]");
		p.put(-2, 0, 0, s.stair + "[facing=west]").put(-2, 0, 1, s.stair + "[facing=west]");
		p.put(2, 0, -1, s.stair + "[facing=east]").put(2, 0, 0, s.stair + "[facing=east]");
		p.put(0, 0, 2, "barrel[facing=up]").put(-1, 0, -2, s.slab);
	}

	/** Cloth over a ridge pole, open at the front (north), a bed and a chest under it. */
	private static void tent(WrothPlan p, Stuff s) {
		for (int z = -2; z <= 2; z++) {
			p.put(-3, 0, z, s.cloth).put(3, 0, z, s.cloth).put(-2, 1, z, s.cloth).put(2, 1, z, s.cloth).put(-1, 2, z, s.cloth).put(1, 2, z, s.cloth).put(0, 3, z, s.cloth);
		}
		p.put(0, 0, 2, s.frame).put(0, 1, 2, s.frame).put(0, 2, 2, s.frame).put(-1, 0, 2, s.cloth).put(1, 0, 2, s.cloth).put(-1, 1, 2, s.cloth).put(1, 1, 2, s.cloth);
		p.put(-2, 0, 2, s.cloth).put(2, 0, 2, s.cloth).put(0, 2, -2, "lantern[hanging=true]");
		p.put(-1, 0, 1, "hay_block[axis=z]").put(-1, 0, 0, s.slab).put(1, 0, 1, "chest[facing=north]").put(1, 0, -1, "barrel[facing=up]");
	}

	/** Four legs, a floor nine up with a rail round it, a ladder and a light. */
	private static void post(WrothPlan p, Stuff s) {
		for (int x = -1; x <= 1; x += 2) {
			for (int z = -1; z <= 1; z += 2) {
				p.fill(x, 0, z, x, 9, z, s.frame).put(x, 10, z, s.slab);
			}
		}
		p.fill(-2, 6, -2, 2, 6, 2, s.slab + "[type=top]").fill(-1, 6, -1, 1, 6, 1, s.floor);
		for (int i = -2; i <= 2; i++) {
			p.put(i, 7, -2, s.stair + "[facing=north]").put(i, 7, 2, s.stair + "[facing=south]");
			p.put(-2, 7, i, s.stair + "[facing=west]").put(2, 7, i, s.stair + "[facing=east]");
		}
		for (int x = -1; x <= 1; x += 2) {
			for (int z = -1; z <= 1; z += 2) {
				p.put(x, 6, z, s.frame).put(x, 7, z, s.frame);
			}
		}
		for (int y = 0; y <= 6; y++) {
			p.put(0, y, 1, s.frame).put(0, y, 0, "ladder[facing=north]");
		}
		p.fill(-2, 10, -2, 2, 10, 2, s.slab).put(0, 11, 0, s.light).put(0, 9, 0, "lantern[hanging=true]");
	}

	/** Oskar's: eight leaning coils of copper round a sunk plate, a works bench and too many notebooks. */
	private static void coils(WrothPlan p) {
		for (int x = -5; x <= 5; x++) {
			for (int z = -5; z <= 5; z++) {
				int far = x * x + z * z;
				if (far <= 28) {
					p.put(x, -1, z, far > 18 ? "polished_deepslate" : far > 6 ? "deepslate_tiles" : "waxed_cut_copper");
				}
			}
		}
		p.put(0, -1, 0, "lodestone").put(0, -2, 0, "sea_lantern");
		int[][] ring = {{4, 0}, {3, 3}, {0, 4}, {-3, 3}, {-4, 0}, {-3, -3}, {0, -4}, {3, -3}};
		for (int i = 0; i < ring.length; i++) {
			int x = ring[i][0], z = ring[i][1], sx = Integer.signum(x), sz = Integer.signum(z), high = 4 + i % 2;
			p.put(x, 0, z, "waxed_copper_block").put(x, 1, z, i % 3 == 0 ? "waxed_weathered_copper" : "waxed_exposed_copper");
			for (int y = 2; y < high; y++) {
				p.put(x, y, z, i % 2 == 0 ? "waxed_copper_block" : "waxed_exposed_copper");
			}
			// (each leans in over the plate at its top)
			p.put(x - sx, high, z - sz, "waxed_cut_copper").put(x, high, z, "waxed_cut_copper_slab[type=bottom]").put(x - sx, high + 1, z - sz, "waxed_lightning_rod[facing=up]");
		}
		p.put(5, 0, 2, "smithing_table").put(5, 0, 1, "chiseled_bookshelf[facing=west]").put(5, 1, 1, "lantern").put(5, 0, -2, "barrel[facing=up]").put(-5, 0, 1, "bookshelf")
			.put(-5, 0, -1, "crafting_table").put(-5, 1, 1, "candle[candles=3,lit=true]");
	}

	/** The lord's hall: a stone foot, posts proud of its walls, a steep roof out past them, a high seat at the far end of a long floor. */
	private static void hall(WrothPlan p, Stuff s) {
		p.fill(-5, -1, -7, 5, -1, 7, s.foot).fill(-3, 0, -5, 3, 0, 5, s.floor);
		p.fill(-4, 0, -6, 4, 0, -6, s.foot).fill(-4, 0, 6, 4, 0, 6, s.foot).fill(-4, 0, -5, -4, 0, 5, s.foot).fill(4, 0, -5, 4, 0, 5, s.foot);
		p.fill(-4, 1, -6, 4, 4, -6, s.wall).fill(-4, 1, 6, 4, 4, 6, s.wall).fill(-4, 1, -5, -4, 4, 5, s.wall).fill(4, 1, -5, 4, 4, 5, s.wall);
		p.fill(-3, 1, -5, 3, 4, 5, "air");
		for (int z = -6; z <= 6; z += 4) {
			for (int side = -1; side <= 1; side += 2) {
				// (the posts stand out from the wall, under the eaves)
				p.fill(5 * side, 0, z, 5 * side, 4, z, s.frame).fill(4 * side, 1, z, 4 * side, 4, z, s.frame);
			}
			p.fill(-3, 5, z, 3, 5, z, s.frame + (s.frame.contains("log") || s.frame.contains("stem") || s.frame.contains("basalt") ? "[axis=x]" : ""));
		}
		for (int z = -4; z <= 4; z += 4) {
			p.put(-4, 2, z, "iron_bars[north=true,south=true]").put(-4, 3, z, "iron_bars[north=true,south=true]");
			p.put(4, 2, z, "iron_bars[north=true,south=true]").put(4, 3, z, "iron_bars[north=true,south=true]");
		}
		for (int i = 0; i <= 5; i++) {
			// (up to the ridge, and a course out past both ends)
			p.fill(-5 + i, 5 + i, -7, -5 + i, 5 + i, 7, s.stair + "[facing=east]").fill(5 - i, 5 + i, -7, 5 - i, 5 + i, 7, s.stair + "[facing=west]");
			if (i > 0) {
				p.fill(-5 + i, 4 + i, -6, 5 - i, 4 + i, -6, s.wall).fill(-5 + i, 4 + i, 6, 5 - i, 4 + i, 6, s.wall);
			}
		}
		p.fill(0, 10, -7, 0, 10, 7, s.frame).fill(0, 11, -7, 0, 11, 7, s.slab);
		p.fill(-1, 1, -6, 1, 3, -6, "air").fill(-1, 0, -7, 1, 0, -7, s.stair + "[facing=south]").put(-1, 4, -6, s.frame).put(0, 4, -6, s.frame).put(1, 4, -6, s.frame);
		p.put(-3, 3, -6, s.light).put(3, 3, -6, s.light);
		// the high seat, and the way up to it
		p.fill(-3, 1, 4, 3, 1, 5, s.foot).fill(-1, 1, 3, 1, 1, 3, s.stair + "[facing=south]").put(0, 2, 5, s.stair + "[facing=south]");
		p.put(-1, 2, 5, s.frame).put(1, 2, 5, s.frame).put(-1, 3, 5, s.slab).put(1, 3, 5, s.slab).put(0, 3, 5, s.cloth).put(0, 4, 5, s.cloth);
		p.put(-3, 2, 5, s.light).put(3, 2, 5, s.light);
		p.fill(0, 1, -5, 0, 1, 2, s.cloth.replace("wool", "carpet"));
		for (int z = -4; z <= 1; z++) {
			p.put(-3, 1, z, s.stair + "[facing=west]").put(-2, 1, z, z % 2 == 0 ? s.slab + "[type=top]" : "air").put(3, 1, z, s.stair + "[facing=east]").put(2, 1, z, z % 2 == 0 ? s.slab + "[type=top]" : "air");
		}
		p.put(0, 4, -2, "lantern[hanging=true]").put(0, 4, 2, "lantern[hanging=true]").put(-3, 1, 2, "barrel[facing=up]").put(3, 1, 2, "chest[facing=west]");
	}
}
