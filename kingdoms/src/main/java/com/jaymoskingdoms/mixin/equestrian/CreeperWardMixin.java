package com.jaymoskingdoms.mixin.equestrian;

import com.jaymoskingdoms.CreeperWard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Court wizard creeper ward: a creeper about to go off inside a warded plot may fizzle instead ({@link CreeperWard#tryPrevent},
 * which plays the fizzle and removes the creeper). Stopped here, before the blast is made, so nothing else hears it.
 */
@Mixin(Creeper.class)
abstract class CreeperWardMixin {
	@Inject(method = "explodeCreeper", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$wardPrevent(CallbackInfo ci) {
		Creeper self = (Creeper) (Object) this;
		if (self.level() instanceof ServerLevel level && CreeperWard.tryPrevent(level, self)) {
			ci.cancel();
		}
	}
}
