package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.seas.DeepWaterGiants;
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
 * Whales and the sea's other giants spawn on their own only in deep, open water ({@link DeepWaterGiants#deepEnough}),
 * whichever mod they come from. Only those spawning naturally or with a new chunk.
 */
@Mixin(SpawnPlacements.class)
abstract class GiantsDeepWaterMixin {
	@ModifyReturnValue(method = "checkSpawnRules", at = @At("RETURN"))
	private static boolean jaymoskingdoms$deepWaterGiants(boolean ok, EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (!ok || reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION || !DeepWaterGiants.giant(type)) {
			return ok;
		}
		return DeepWaterGiants.deepEnough(level, pos);
	}
}
