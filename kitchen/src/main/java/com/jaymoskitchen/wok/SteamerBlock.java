package com.jaymoskitchen.wok;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The bamboo steamer: one to {@link #MAX_BASKETS} baskets stacked (use another steamer on it to add one), set on a
 * wok over a fire. Then it is the {@link com.jaymoskitchen.cooking.Station#STEAMER}: each basket steams one thing (rice,
 * buns or dumplings) and the lid is lifted by hand when they're done (cooking/hands/SteamRun). Farmer's Delight's
 * bamboo basket art (MIT, CREDITS-delight.txt) on our own model.
 */
public class SteamerBlock extends Block {
	public static final int MAX_BASKETS = 3;
	public static final IntegerProperty BASKETS = IntegerProperty.create("baskets", 1, MAX_BASKETS);

	private static final VoxelShape[] SHAPES = {
		Block.box(2, 0, 2, 14, 5, 14), Block.box(2, 0, 2, 14, 9, 14), Block.box(2, 0, 2, 14, 13, 14)};

	public SteamerBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(BASKETS, 1));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BASKETS);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES[state.getValue(BASKETS) - 1];
	}

	@Override
	protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
		return !context.isSecondaryUseActive() && context.getItemInHand().is(asItem()) && state.getValue(BASKETS) < MAX_BASKETS
			|| super.canBeReplaced(state, context);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState here = context.getLevel().getBlockState(context.getClickedPos());
		if (here.is(this)) {
			return here.setValue(BASKETS, Math.min(MAX_BASKETS, here.getValue(BASKETS) + 1));
		}
		return defaultBlockState();
	}

	/** Baskets stacked at a spot (0: no steamer there). */
	public static int baskets(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof SteamerBlock ? state.getValue(BASKETS) : 0;
	}

	/** A steamer sitting on a wok that a fire heats. */
	public static boolean steaming(Level level, BlockPos pos) {
		return level.getBlockState(pos.below()).getBlock() instanceof WokBlock && com.jaymoskitchen.delight.CookwareBlock.heated(level, pos.below());
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(3) == 0 && steaming(level, pos)) {
			double top = pos.getY() + SHAPES[state.getValue(BASKETS) - 1].max(net.minecraft.core.Direction.Axis.Y);
			level.addParticle(ParticleTypes.CLOUD, pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.5, top, pos.getZ() + 0.5
				+ (random.nextDouble() - 0.5) * 0.5, 0, 0.03, 0);
		}
	}
}
