package com.jaymoskingdoms.mixin.hearthstead;

import com.jaymoskingdoms.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@link HearthsteadMadeChunksMixin} for the one guard on a village itself: the style it reads from the biome at its
 * centre, which asks {@link Loaded#made} too, so a centre still being made waits for a later look instead of the land.
 */
@Pseudo
@Mixin(targets = "com.hearthstead.life.VillageLife$Village", remap = false)
abstract class HearthsteadVillageMadeMixin {
	@Redirect(method = "style", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isLoaded(Lnet/minecraft/core/BlockPos;)Z"),
		require = 0)
	private boolean jaymoskingdoms$made(ServerLevel level, BlockPos pos) {
		return Loaded.made(level, pos);
	}
}
