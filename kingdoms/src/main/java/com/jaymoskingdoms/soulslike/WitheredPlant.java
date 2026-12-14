package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A withered plant, which turns back into a living one when the withered ground under it does. */
interface WitheredPlant {
	void turnBack(ServerLevel level, BlockPos pos);
}
