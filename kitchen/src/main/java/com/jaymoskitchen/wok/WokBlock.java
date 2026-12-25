package com.jaymoskitchen.wok;

import com.jaymoskitchen.delight.CookwareBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The iron wok, set down over a fire like the pan and pot ({@link CookwareBlock}): over any heat source it is the
 * {@link com.jaymoskitchen.cooking.Station#WOK}, where the tossed dishes are cooked by hand (cooking/hands/WokRun). A
 * soul campfire, a stove or a burning furnace under it is a hotter fire ({@link #hotter}). Learned from a Mohknee cook
 * and forged at the Tinker's Anvil: it has no crafting recipe.
 */
public class WokBlock extends CookwareBlock {
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 6, 15);

	public WokBlock(Properties properties) {
		super(properties, false);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	/** How hot the fire under a wok (or a steamer's wok) is: 1, or more over a soul campfire, a stove or a burning furnace. */
	public static float hotter(Level level, BlockPos wok) {
		BlockState below = level.getBlockState(wok.below());
		boolean lit = !below.hasProperty(BlockStateProperties.LIT) || below.getValue(BlockStateProperties.LIT);
		if (!lit) {
			return 1.0F;
		}
		if (below.is(Blocks.SOUL_CAMPFIRE) || below.is(Blocks.FURNACE) || below.is(Blocks.BLAST_FURNACE) || below.is(Blocks.SMOKER)
			|| below.getBlock() instanceof com.jaymoskitchen.delight.StoveBlock) {
			return HOT;
		}
		return 1.0F;
	}

	/** The hotter fire's heat (cooks this much faster, calls for tosses this much more often, burns this much sooner). */
	public static final float HOT = 1.35F;

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (!state.getValue(HEATED)) {
			return;
		}
		double x = pos.getX() + 0.5, y = pos.getY() + 0.4, z = pos.getZ() + 0.5;
		if (random.nextInt(3) == 0) {
			level.addParticle(ParticleTypes.SMOKE, x + (random.nextDouble() - 0.5) * 0.6, y, z + (random.nextDouble() - 0.5) * 0.6, 0, 0.02, 0);
		}
		if (random.nextInt(10) == 0) {
			com.jaymoskitchen.sound.KitchenSounds.cookwareLocal(level, pos, false);
		}
	}
}
