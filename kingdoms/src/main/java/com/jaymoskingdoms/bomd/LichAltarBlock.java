package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * The Chiseled Stone Altar at the Night Lich's tower (Bosses of Mass Destruction's {@code ChiseledStoneAltarBlock};
 * LGPL-3.0, miyo6032): four stand in a ring round the tower's top floor, and a soul star set on each lights it. When the
 * fourth is lit, the altars crumble and the Night Lich comes. Unbreakable; gives a comparator full strength when lit.
 */
public final class LichAltarBlock extends Block {
	public static final MapCodec<LichAltarBlock> CODEC = simpleCodec(LichAltarBlock::new);
	public static final BooleanProperty LIT = BlockStateProperties.LIT;

	public LichAltarBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(LIT, false));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(LIT, false);
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
		return state.getValue(LIT) ? 15 : 0;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(LIT)) {
			if (random.nextInt(3) == 0) {
				level.addParticle(Fx.mote(NightLich.BLUE, 0.8F), pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.8, pos.getY() + 1.05,
					pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.8, 0.0, 0.05, 0.0);
			}
		} else if (random.nextInt(2) == 0) {
			level.addParticle(Fx.mote(0xDDDDDD, 0.6F), pos.getX() + 0.5 + (random.nextDouble() - 0.5), pos.getY() + 2.0 + (random.nextDouble() - 0.5),
				pos.getZ() + 0.5 + (random.nextDouble() - 0.5), 0.0, -0.05, 0.0);
		}
	}
}
