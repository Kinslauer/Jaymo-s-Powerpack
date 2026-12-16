package com.jaymoskingdoms.starlight;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * The swamp's floating plants: the moonlight lily pad and duckweed (vanilla keeps the lily pad's constructor to itself), and
 * the starlit lily pad, whose flower bone meal opens and lights, as upstream's.
 */
public class StarlightLilyPadBlock extends LilyPadBlock {
	public StarlightLilyPadBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	/** The starlit lily pad: a closed bud until bone meal opens it into a glowing flower. */
	public static class Starlit extends StarlightLilyPadBlock implements BonemealableBlock {
		public static final BooleanProperty LIT = BooleanProperty.create("lit");

		public Starlit(BlockBehaviour.Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(LIT, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(LIT);
		}

		@Override
		public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
			return !state.getValue(LIT);
		}

		@Override
		public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
			return true;
		}

		@Override
		public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
			level.setBlockAndUpdate(pos, state.setValue(LIT, true));
		}
	}
}
