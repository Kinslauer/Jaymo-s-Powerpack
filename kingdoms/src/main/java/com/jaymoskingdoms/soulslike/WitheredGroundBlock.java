package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Withered dirt or grass (Soulslike Weaponry's {@code WitheredBlock}): smoking, wearing down the armour of a player on it.
 * In the light it ages, like frosted ice melting, and at its last age turns back into what it was, and its withered plant
 * with it; a patch heals from its edges in.
 */
public class WitheredGroundBlock extends Block {
	public static final IntegerProperty AGE = BlockStateProperties.AGE_3;
	/** The oldest it gets, and the light it needs to age at age 0 (less as it ages). */
	static final int OLDEST = 3, LIGHT = 11;
	/** Ticks between its looks at the light. */
	static final int LOOK_MIN = 20, LOOK_MAX = 40;
	private final Block was;

	public WitheredGroundBlock(BlockBehaviour.Properties properties, Block was) {
		super(properties);
		this.was = was;
		this.registerDefaultState(this.stateDefinition.any().setValue(AGE, 0));
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		if (entity instanceof LivingEntity living) {
			Withering.wear(level, living);
		}
		super.stepOn(level, pos, state, entity);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		level.addParticle(ParticleTypes.SMOKE, pos.getX() + random.nextDouble(), pos.getY() + 1.1, pos.getZ() + random.nextDouble(), 0.0, 0.0, 0.0);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		this.tick(state, level, pos, random);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if ((random.nextInt(3) == 0 || this.fewAround(level, pos, 4)) && level.getMaxLocalRawBrightness(pos.above()) > LIGHT - state.getValue(AGE)
			&& this.age(state, level, pos)) {
			for (Direction d : Direction.values()) {
				BlockPos next = pos.relative(d);
				BlockState there = level.getBlockState(next);
				if (there.is(this) && !this.age(there, level, next)) {
					level.scheduleTick(next, this, Mth.nextInt(random, LOOK_MIN, LOOK_MAX));
				}
			}
			return;
		}
		level.scheduleTick(pos, this, Mth.nextInt(random, LOOK_MIN, LOOK_MAX));
	}

	/** Ages it a step, or turns it back when it's oldest; whether it turned back. */
	private boolean age(BlockState state, ServerLevel level, BlockPos pos) {
		int age = state.getValue(AGE);
		if (age < OLDEST) {
			level.setBlock(pos, state.setValue(AGE, age + 1), Block.UPDATE_CLIENTS);
			return false;
		}
		this.turnBack(level, pos);
		return true;
	}

	/** Back to age 0 (the Monarch of Chaos is near). */
	void freshen(BlockState state, ServerLevel level, BlockPos pos) {
		if (state.getValue(AGE) != 0) {
			level.setBlock(pos, state.setValue(AGE, 0), Block.UPDATE_CLIENTS);
		}
	}

	/** Whether fewer than {@code most} of its neighbours are withered like it. */
	private boolean fewAround(Level level, BlockPos pos, int most) {
		int n = 0;
		for (Direction d : Direction.values()) {
			if (level.getBlockState(pos.relative(d)).is(this) && ++n >= most) {
				return false;
			}
		}
		return true;
	}

	private void turnBack(ServerLevel level, BlockPos pos) {
		level.setBlockAndUpdate(pos, this.was.defaultBlockState());
		BlockPos up = pos.above();
		if (level.getBlockState(up).getBlock() instanceof WitheredPlant plant) {
			plant.turnBack(level, up);
		}
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AGE);
	}
}
