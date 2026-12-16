package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The lunaris cactus of the Crystallized Desert, as upstream's: a cactus up to three tall that pricks what touches it. Its
 * top grows a fruit when the stalk below is three tall; the fruit drops lunaris cactus fruit, and shears carve it in place.
 */
public class LunarisCactusBlock extends Block {
	public static final IntegerProperty AGE = BlockStateProperties.AGE_15;
	public static final BooleanProperty FRUIT = BooleanProperty.create("fruit");
	/** The age at which it grows on, the tallest a stalk grows, and how much a prick hurts, as vanilla's cactus. */
	static final int GROWN = 15, TALLEST = 3;
	static final float PRICK = 1.0F;
	private static final VoxelShape COLLISION = Block.box(1.0, 0.0, 1.0, 15.0, 15.0, 15.0);
	private static final VoxelShape OUTLINE = Block.box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0);

	public LunarisCactusBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(AGE, 0).setValue(FRUIT, false));
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!stack.is(Items.SHEARS) || !state.getValue(FRUIT)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!level.isClientSide()) {
			level.setBlockAndUpdate(pos, Starlight.CARVED_LUNARIS_CACTUS_FRUIT.defaultBlockState());
			stack.hurtAndBreak(1, player, hand);
			level.playSound(null, pos, SoundEvents.PUMPKIN_CARVE, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!state.canSurvive(level, pos)) {
			level.destroyBlock(pos, true);
		}
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockPos above = pos.above();
		if (!level.isEmptyBlock(above) || state.getValue(FRUIT)) {
			return;
		}
		int tall = 1;
		while (level.getBlockState(pos.below(tall)).is(this)) {
			tall++;
		}
		if (tall > TALLEST) {
			return;
		}
		int age = state.getValue(AGE);
		if (age == GROWN) {
			level.setBlockAndUpdate(above, this.defaultBlockState().setValue(FRUIT, tall == TALLEST));
			level.setBlock(pos, state.setValue(AGE, 0), Block.UPDATE_NONE);
		} else {
			level.setBlock(pos, state.setValue(AGE, age + 1), Block.UPDATE_NONE);
		}
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return COLLISION;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return OUTLINE;
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighborPos, BlockState neighbor, RandomSource random) {
		if (!state.canSurvive(level, pos)) {
			ticks.scheduleTick(pos, this, 1);
		}
		return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
	}

	/** As vanilla's cactus: nothing solid (nor lava) beside it, on sand or a stalk with no fruit, and no water above. */
	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos beside = pos.relative(side);
			if (level.getBlockState(beside).isSolid() || level.getFluidState(beside).is(FluidTags.LAVA)) {
				return false;
			}
		}
		BlockState below = level.getBlockState(pos.below());
		boolean onStalk = below.is(this) && !below.getValue(FRUIT);
		return (onStalk || below.is(BlockTags.SAND)) && level.getFluidState(pos.above()).isEmpty();
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		if (!state.getValue(FRUIT) && level instanceof ServerLevel server) {
			entity.hurtServer(server, level.damageSources().cactus(), PRICK);
		}
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AGE, FRUIT);
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}
}
