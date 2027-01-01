package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.MoonFestival;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.UpdateActivityFromSchedule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A villager at the full moon festival isn't sent to bed by the hour ({@link MoonFestival#keepsUp}). */
@Mixin(UpdateActivityFromSchedule.class)
abstract class VillagerFestivalMixin {
	@Inject(method = "lambda$create$1", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$keepUp(ServerLevel level, LivingEntity body, long time, CallbackInfoReturnable<Boolean> cir) {
		if (MoonFestival.keepsUp(body)) {
			cir.setReturnValue(true);
		}
	}
}
