package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.primal.HeapedNest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.jspecify.annotations.Nullable;

/**
 * The cranes' nest: a heap on the bank of a paddy with one egg or two in it, which the pair built ({@link Crane}) and take
 * turns to sit on. It hatches only while one of them is on it. Shears or silk touch take up an empty or a full one whole;
 * broken, the eggs are lost, and the pair leave.
 */
public class CraneNest extends HeapedNest {
	public static final IntegerProperty EGGS = IntegerProperty.create("eggs", 0, 2);
	public static final IntegerProperty HATCH = BlockStateProperties.HATCH;
	/** How near a paddy's plants it is built (blocks), where it stands by open water. */
	static final int FIELD = 3;

	public CraneNest(Properties properties) {
		super(properties);
		this.registerDefaultState(this.rimmed().setValue(EGGS, 0).setValue(HATCH, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(EGGS, HATCH);
	}

	/** A place to nest: an old nest standing empty, or dry ground at the water's edge of a paddy. */
	static boolean spot(LevelReader level, BlockPos pos, BlockState state) {
		if (state.is(BlossomAnimals.CRANE_NEST)) {
			return state.getValue(EGGS) == 0;
		}
		BlockPos under = pos.below();
		BlockState ground = level.getBlockState(under);
		if (!state.isAir() || !ground.isFaceSturdy(level, under, Direction.UP) || ground.is(BlockTags.LEAVES) || !level.getBlockState(pos.above()).isAir()) {
			return false;
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos beside = under.relative(d);
			if (!level.getFluidState(beside).is(FluidTags.WATER)) {
				continue;
			}
			if (level.getBlockState(beside).getBlock() instanceof CropBlock) {
				return true;
			}
			for (BlockPos p : BlockPos.betweenClosed(under.offset(-FIELD, 0, -FIELD), under.offset(FIELD, 1, FIELD))) {
				if (level.getBlockState(p).getBlock() instanceof CropBlock) {
					return true;
				}
			}
		}
		return false;
	}

	/** Builds it at {@code pos} (or takes up the old one there) and lays {@code eggs} in it. */
	static void lay(ServerLevel level, BlockPos pos, int eggs) {
		level.setBlockAndUpdate(pos, sides(level, pos, BlossomAnimals.CRANE_NEST.defaultBlockState()).setValue(EGGS, eggs));
		level.playSound(null, pos, SoundEvents.CHICKEN_EGG, SoundSource.BLOCKS, 1.0F, 0.7F);
	}

	/** The eggs come on a step under the one sitting on them: cracked, cracked more, then hatched. Returns how many chicks came out. */
	static int brood(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		int eggs = state.is(BlossomAnimals.CRANE_NEST) ? state.getValue(EGGS) : 0;
		if (eggs == 0) {
			return 0;
		}
		int step = state.getValue(HATCH);
		if (step < 2) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.7F, 0.9F + level.getRandom().nextFloat() * 0.2F);
			level.setBlock(pos, state.setValue(HATCH, step + 1), Block.UPDATE_CLIENTS);
			return 0;
		}
		level.levelEvent(2001, pos, Block.getId(Blocks.TURTLE_EGG.defaultBlockState()));
		level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 0.7F, 1.0F);
		level.setBlockAndUpdate(pos, state.setValue(EGGS, 0).setValue(HATCH, 0));
		return eggs;
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
		super.playerDestroy(level, player, pos, state, entity, tool);
		if (state.getValue(EGGS) > 0) {
			Crane.robbed(level, pos, player);
		}
	}
}
