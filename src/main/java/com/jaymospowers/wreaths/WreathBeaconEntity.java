package com.jaymospowers.wreaths;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Lightweight marker block entity for {@link WreathBeaconBlock}, so nearby beacons are found through chunk maps instead of block scans. */
public final class WreathBeaconEntity extends BlockEntity {
	public WreathBeaconEntity(BlockPos pos, BlockState state) {
		super(WreathBlocks.BEACON_ENTITY, pos, state);
	}
}
