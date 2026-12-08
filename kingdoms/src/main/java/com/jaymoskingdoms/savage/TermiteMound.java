package com.jaymoskingdoms.savage;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;

/**
 * A termite mound: a tower of chewed earth, which the termites in it keep stocked as long as dry plant (dead bush, dry
 * grass) lies within reach. A mound with no dry plant near it starves down to an empty shell, and one that has fed to
 * the full sends out a new one. A stocked mound keeps its soil: coarse earth round it is turned to dirt. The aardvark
 * ({@link Aardvark}) opens stocked mounds to eat, which takes their stock down; a mound it has emptied fills again if
 * there is still dry plant near, and does not if there is not. Broken by hand it drops itself, and one set down on bare
 * earth is a gift to the aardvarks (they come to it, and take it from the hand).
 */
public class TermiteMound extends Block {
	public static final IntegerProperty STOCK = IntegerProperty.create("stock", 0, Savage.STOCK_MAX);
	/** How far (blocks each way, and up and down) the termites forage for dry plant. */
	static final int FOOD_REACH = 5, FOOD_HEIGHT = 2;
	/** On a random tick with food near: the stock grows 1 in n; a full mound sends out a new one 1 in n. */
	static final int GROW_ONE_IN = 3, SPREAD_ONE_IN = 6;
	/** On a random tick with no food near, the stock falls 1 in n. */
	static final int STARVE_ONE_IN = 4;
	/** A new mound is raised at least this far and at most this far from its parent, and only where fewer than {@link #CROWD} mounds stand within the reach. */
	static final int SPREAD_MIN = 3, SPREAD_REACH = 7, CROWD = 6;
	/** A stocked mound's soil: 1 in n ticks it turns one coarse earth block within this reach to dirt. */
	static final int SOIL_ONE_IN = 4, SOIL_REACH = 2;

	public TermiteMound(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(STOCK, Savage.STOCK_PLACED));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(STOCK);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int stock = state.getValue(STOCK);
		if (food(level, pos)) {
			if (stock < Savage.STOCK_MAX) {
				if (random.nextInt(GROW_ONE_IN) == 0) {
					level.setBlock(pos, state.setValue(STOCK, stock + 1), Block.UPDATE_CLIENTS);
				}
			} else if (random.nextInt(SPREAD_ONE_IN) == 0) {
				spread(level, pos, random);
			}
		} else if (stock > 0 && random.nextInt(STARVE_ONE_IN) == 0) {
			level.setBlock(pos, state.setValue(STOCK, stock - 1), Block.UPDATE_CLIENTS);
		}
		if (stock >= Savage.STOCK_RICH && random.nextInt(SOIL_ONE_IN) == 0) {
			BlockPos soil = pos.offset(random.nextInt(2 * SOIL_REACH + 1) - SOIL_REACH, -random.nextInt(2), random.nextInt(2 * SOIL_REACH + 1) - SOIL_REACH);
			if (level.getBlockState(soil).is(Blocks.COARSE_DIRT)) {
				level.setBlock(soil, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	/** Whether dry plant lies within the termites' reach. */
	static boolean food(ServerLevel level, BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-FOOD_REACH, -FOOD_HEIGHT, -FOOD_REACH), pos.offset(FOOD_REACH, FOOD_HEIGHT, FOOD_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.is(Blocks.DEAD_BUSH) || s.is(Blocks.SHORT_DRY_GRASS) || s.is(Blocks.TALL_DRY_GRASS)) {
				return true;
			}
		}
		return false;
	}

	/** How many mounds stand within {@code reach} of {@code pos}, counting only those holding at least {@code minStock}. */
	static long mounds(ServerLevel level, BlockPos pos, int reach, int minStock) {
		return level.getBlockStatesIfLoaded(new AABB(pos).inflate(reach, 3, reach))
			.filter(s -> s.is(Savage.TERMITE_MOUND) && s.getValue(STOCK) >= minStock).count();
	}

	/** A full mound raises a new one on bare earth a little way off, if the ground there is not already crowded with them. */
	private static void spread(ServerLevel level, BlockPos pos, RandomSource random) {
		int dx = random.nextInt(2 * SPREAD_REACH + 1) - SPREAD_REACH, dz = random.nextInt(2 * SPREAD_REACH + 1) - SPREAD_REACH;
		if (dx * dx + dz * dz < SPREAD_MIN * SPREAD_MIN) {
			return;
		}
		for (int dy = 2; dy >= -2; dy--) {
			BlockPos at = pos.offset(dx, dy, dz);
			if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).is(BlockTags.DIRT)) {
				if (mounds(level, at, SPREAD_REACH, 0) < CROWD) {
					level.setBlock(at, Savage.TERMITE_MOUND.defaultBlockState().setValue(STOCK, Savage.STOCK_NEW), Block.UPDATE_ALL);
				}
				return;
			}
		}
	}
}
