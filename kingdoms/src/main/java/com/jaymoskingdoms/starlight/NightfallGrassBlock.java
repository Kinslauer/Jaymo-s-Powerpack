package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Nightfall grass: the Starlight's grass. Like vanilla grass it spreads onto nightfall dirt in light, turns back to dirt
 * when something solid covers it, and shows snow on its sides under a snow layer. Its colour is the biome's grass colour
 * ({@code StarlightClient}). The swamp's fantasy grass is the same on nightfall mud.
 */
public class NightfallGrassBlock extends Block {
	// ---- tuning (vanilla grass's numbers) ----
	/** Light needed above a dirt block for the grass to spread onto it. */
	public static final int SPREAD_LIGHT = 9;
	/** Spread attempts per random tick, in a 3x5x3 box (3 down, 1 up). */
	public static final int SPREAD_TRIES = 4;

	public static final BooleanProperty SNOWY = BooleanProperty.create("snowy");
	/** The ground it grows on, and turns back to. */
	private final Block dirt;

	public NightfallGrassBlock(BlockBehaviour.Properties properties) {
		this(Starlight.NIGHTFALL_DIRT, properties);
	}

	public NightfallGrassBlock(Block dirt, BlockBehaviour.Properties properties) {
		super(properties);
		this.dirt = dirt;
		this.registerDefaultState(this.stateDefinition.any().setValue(SNOWY, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SNOWY);
	}

	private static boolean snowy(BlockState above) {
		return above.is(BlockTags.SNOW);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(SNOWY, snowy(context.getLevel().getBlockState(context.getClickedPos().above())));
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		return direction == Direction.UP ? state.setValue(SNOWY, snowy(neighbour)) : state;
	}

	/** Something solid sits on this block's top (the grass can't live there). */
	private static boolean smothered(ServerLevel level, BlockPos pos) {
		BlockPos above = pos.above();
		return level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (smothered(level, pos)) {
			level.setBlockAndUpdate(pos, this.dirt.defaultBlockState());
			return;
		}
		if (level.getMaxLocalRawBrightness(pos.above()) < SPREAD_LIGHT) {
			return;
		}
		for (int i = 0; i < SPREAD_TRIES; i++) {
			BlockPos target = pos.offset(random.nextInt(3) - 1, random.nextInt(5) - 3, random.nextInt(3) - 1);
			if (level.getBlockState(target).is(this.dirt) && !smothered(level, target)
				&& level.getMaxLocalRawBrightness(target.above()) >= SPREAD_LIGHT) {
				level.setBlockAndUpdate(target, this.defaultBlockState().setValue(SNOWY, snowy(level.getBlockState(target.above()))));
			}
		}
	}
}
