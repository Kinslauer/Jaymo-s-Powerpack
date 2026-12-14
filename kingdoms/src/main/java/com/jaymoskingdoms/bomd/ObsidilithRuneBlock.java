package com.jaymoskingdoms.bomd;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The rune that crowns the Obsidilith's pillars (Bosses of Mass Destruction's {@code ObsidilithRuneBlock}; LGPL-3.0,
 * miyo6032): half a second after it's set it binds itself to any Obsidilith within 15 blocks across and 40 up or down,
 * which can't be hurt while it stands.
 */
public final class ObsidilithRuneBlock extends Block {
	public static final MapCodec<ObsidilithRuneBlock> CODEC = simpleCodec(ObsidilithRuneBlock::new);
	static final int LINK_DELAY = 10;

	public ObsidilithRuneBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		super.onPlace(state, level, pos, oldState, movedByPiston);
		level.scheduleTick(pos, this, LINK_DELAY);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		for (Obsidilith boss : level.getEntitiesOfClass(Obsidilith.class, new AABB(pos).inflate(15.0, 40.0, 15.0))) {
			boss.linkRune(pos);
		}
	}
}
