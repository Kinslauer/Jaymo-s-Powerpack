package com.jaymospowers.wreaths;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Lightweight marker block entity for {@link CitadelCoreBlock}. */
public final class CitadelCoreEntity extends BlockEntity {
	public CitadelCoreEntity(BlockPos pos, BlockState state) {
		super(WreathBlocks.CORE_ENTITY, pos, state);
	}
}
