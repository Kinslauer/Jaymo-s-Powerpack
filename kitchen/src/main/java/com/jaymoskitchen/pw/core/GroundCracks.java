package com.jaymoskitchen.pw.core;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

/** Stand-in for Powers' ground cracks (a power landing's decal): Kitchen draws none. */
public final class GroundCracks {
	private GroundCracks() {
	}

	public static void crack(ServerLevel level, BlockPos under, RandomSource random, int length) {
	}
}
