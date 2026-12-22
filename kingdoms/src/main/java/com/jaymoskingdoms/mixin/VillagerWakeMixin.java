package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Gaols;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.WakeUp;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A jailer gone to bed in his guard room stays there till morning: the brain's wake-up (out of bed whenever the
 * schedule isn't rest) is skipped for him ({@link Gaols#keptAsleep}). A call or a noise still gets him up. So for a ruler
 * in the royal bed, and a guard off watch, till their time to get up ({@link com.jaymoskingdoms.NightRest#keptAsleep}).
 */
@Mixin(WakeUp.class)
abstract class VillagerWakeMixin {
	@Inject(method = "lambda$create$1", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$keptAsleep(ServerLevel level, LivingEntity body, long time, CallbackInfoReturnable<Boolean> cir) {
		if (Gaols.keptAsleep(body) || com.jaymoskingdoms.NightRest.keptAsleep(body)) {
			cir.setReturnValue(false);
		}
	}
}
