package com.jaymoskingdoms.mixin.tweaks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fish come in where you can see them (Andy's pick, 2026-12-26: "new schools come in 24 to 40 blocks from you instead of up to 64").
 * The game puts fish down anywhere from 24 to 128 blocks from a player and takes them away again past 64, so most of a stretch of
 * sea's fish swam too far off to see, and counted against its cap ({@link MonsterCapMixin}) all the same. Now none comes in further
 * than {@link #jaymoskingdoms$FAR} blocks from the nearest player: the same number of fish, but round you. And none
 * goes into water that's fished down to what it has left ({@code seas.Nursery}).
 */
@Mixin(NaturalSpawner.class)
abstract class FishNearMixin {
	@Unique
	private static final double jaymoskingdoms$FAR = 40.0;

	@Inject(method = "isValidSpawnPostitionForType", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$fishNear(ServerLevel level, MobCategory category, StructureManager structures, ChunkGenerator generator,
		MobSpawnSettings.SpawnerData data, BlockPos.MutableBlockPos pos, double distanceToPlayerSqr, CallbackInfoReturnable<Boolean> cir) {
		if (category == MobCategory.WATER_AMBIENT && (distanceToPlayerSqr > jaymoskingdoms$FAR * jaymoskingdoms$FAR
			|| !com.jaymoskingdoms.seas.Nursery.room(level, pos))) {
			cir.setReturnValue(false);
		}
	}
}
