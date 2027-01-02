package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.Loaded;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Country Roads looks several times a second whether each player is on a road, to quicken them. Just carried a long way, they
 * are over land still being made, and the look held the whole server still until it was: such land has no road under them yet.
 */
@Mixin(targets = "io.github.profetgit.countryroads.perk.RoadSpeed", remap = false)
abstract class RoadSpeedLoadedMixin {
	@Inject(method = "onRoad", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$landIsThere(ServerLevel level, Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (!Loaded.under(entity)) {
			cir.setReturnValue(false);
		}
	}
}
