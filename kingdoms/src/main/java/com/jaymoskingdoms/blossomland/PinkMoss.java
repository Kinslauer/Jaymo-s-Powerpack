package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.KitchenCompat;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.chunk.ChunkGenerator;

/**
 * Pink moss (Andy's Mohknee pick mo-moss: "Whole slopes go pink in spring"): the creeping phlox the blossom folk call
 * pink moss, a low mat of needle leaves that covers whole hillsides on Mohknee ({@link Slopes}) and flowers pink in spring.
 * The rest of the year it is green. It comes into flower and goes out of it a few at a time, as the game's random ticks
 * reach it; in a world with no seasons it is always in flower.
 */
public class PinkMoss extends CarpetBlock {
	public static final BooleanProperty FLOWERING = BooleanProperty.create("flowering");
	/** The season's look as the server last saw it, for the land as it's made (worldgen has no season of its own to ask). */
	private static volatile boolean flowering = true;

	PinkMoss(Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(FLOWERING, true));
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 200 == 0) {
				flowering = flowers(server.overworld());
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> flowering = flowers(server.overworld()));
	}

	/** In flower in spring, and always in a world with no seasons. */
	static boolean flowers(Level level) {
		String season = KitchenCompat.season(level);
		return season == null || season.equals("spring");
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FLOWERING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FLOWERING, flowers(context.getLevel()));
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		boolean now = flowers(level);
		if (state.getValue(FLOWERING) != now) {
			level.setBlock(pos, state.setValue(FLOWERING, now), Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * (It reads the ground by the world-surface heightmap, which the game keeps both while features are laid and after: the
	 * worldgen-only one isn't kept up in a live world (made once when first asked for, it never follows a block set after),
	 * so a test or command that lays it there would read the ground as it was.)
	 * <p>
	 * A hillside of pink moss: where the ground within {@link #REACH} of the spot rises and falls at least {@link #RELIEF}
	 * blocks, a ragged round patch {@link #LEAST} to {@link #LEAST} + {@link #MORE} across laid over the open grass.
	 */
	public record Slopes() implements Feature {
		static final int LEAST = 6, MORE = 7, REACH = 8, RELIEF = 4;
		public static final MapCodec<Slopes> CODEC = MapCodec.unit(new Slopes());

		@Override
		public MapCodec<Slopes> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
			for (int dx = -REACH; dx <= REACH; dx += 4) {
				for (int dz = -REACH; dz <= REACH; dz += 4) {
					int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, origin.getX() + dx, origin.getZ() + dz);
					low = Math.min(low, y);
					high = Math.max(high, y);
				}
			}
			if (high - low < RELIEF) {
				return false;
			}
			int radius = LEAST + random.nextInt(MORE);
			BlockState moss = BlossomWilds.PINK_MOSS.defaultBlockState().setValue(FLOWERING, flowering);
			boolean laid = false;
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int dx = -radius; dx <= radius; dx++) {
				for (int dz = -radius; dz <= radius; dz++) {
					double d = Math.sqrt(dx * dx + dz * dz) / radius;
					// (a ragged edge: thinning out over its last third)
					if (d > 1.0 || d > 0.66 && random.nextDouble() < (d - 0.66) * 3.0) {
						continue;
					}
					int x = origin.getX() + dx, z = origin.getZ() + dz;
					at.set(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
					BlockState here = level.getBlockState(at);
					if (!level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK) || !(here.isAir() || here.is(Blocks.SHORT_GRASS))) {
						continue;
					}
					level.setBlock(at, moss, Block.UPDATE_CLIENTS);
					laid = true;
				}
			}
			return laid;
		}
	}

	/** (It holds to grass and earth, as a mat of moss does.) */
	@Override
	protected boolean canSurvive(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
		BlockState under = level.getBlockState(pos.below());
		return under.is(BlockTags.SUBSTRATE_OVERWORLD) || super.canSurvive(state, level, pos);
	}
}
