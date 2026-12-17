package com.jaymoskingdoms.mixin.fifth;

import com.jaymoskingdoms.wild.DevilsPalm;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Night monsters come twice as thick near the Devil's Palm ({@link DevilsPalm#again}). */
@Mixin(NaturalSpawner.class)
abstract class DevilsPalmSpawnMixin {
	@Inject(method = "spawnCategoryForChunk", at = @At("RETURN"))
	private static void jaymoskingdoms$wornThin(MobCategory category, ServerLevel level, LevelChunk chunk, NaturalSpawner.SpawnPredicate filter,
		NaturalSpawner.AfterSpawnCallback callback, CallbackInfo ci) {
		DevilsPalm.again(category, level, chunk, filter, callback);
	}
}
