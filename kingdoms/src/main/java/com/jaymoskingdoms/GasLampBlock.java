package com.jaymoskingdoms;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * A steam town's gas lamp ({@link GasLamps}): a blackened iron post with a glass lamp on top, fed from the town's gas, so
 * it needs no oil and nobody to trim it. It lights itself at dusk and goes out at dawn ({@link #LIT}), each lamp on its own
 * random tick, so a street's lamps come on one after another over a minute or two rather than all at once.
 */
public class GasLampBlock extends Block {
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	/** The light it gives lit. */
	static final int LIGHT = 15;
	/** When it lights and when it goes out (time of day, ticks): sunset to sunrise. */
	static final long LIGHT_FROM = 12000L, OUT_AT = 23500L;

	private static final VoxelShape OUTLINE = Block.box(5, 0, 5, 11, 32, 11), POST = Block.box(6, 0, 6, 10, 24, 10);

	public GasLampBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(LIT, false));
	}

	/** Whether a gas lamp burns at this hour in {@code level}. */
	static boolean dark(ServerLevel level) {
		long t = Royals.timeOfDay(level);
		return t >= LIGHT_FROM && t < OUT_AT;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(LIT, context.getLevel() instanceof ServerLevel level && dark(level));
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		boolean dark = dark(level);
		if (state.getValue(LIT) != dark) {
			level.setBlockAndUpdate(pos, state.setValue(LIT, dark));
			if (dark) {
				// the gas catches with a soft pop
				level.playSound(null, pos.getX() + 0.5, pos.getY() + 1.7, pos.getZ() + 0.5, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.4F,
					0.6F + random.nextFloat() * 0.2F);
			}
		}
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return OUTLINE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return POST;
	}
}
