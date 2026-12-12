package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.seas.SeaFloorThinning;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Starfish and sea urchins spawning on their own (naturally or with a new chunk) are held back to about a quarter
 * ({@link SeaFloorThinning}). Spawn eggs, spawners, breeding and commands are untouched.
 */
@Mixin(SpawnPlacements.class)
abstract class SeaFloorSpawnMixin {
	@ModifyReturnValue(method = "checkSpawnRules", at = @At("RETURN"))
	private static boolean jaymoskingdoms$fewerOnSeaFloor(boolean ok, EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos,
		RandomSource random) {
		if (!ok || reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION || !SeaFloorThinning.thinned(type)) {
			return ok;
		}
		return SeaFloorThinning.allow(level, reason, pos, random);
	}
}
