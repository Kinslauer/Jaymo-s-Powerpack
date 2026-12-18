package com.jaymospowers.mixin;

import com.jaymospowers.core.FarSounds;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every explosion, from any mod, is heard by players past vanilla's 64 blocks out to its reach ({@link FarSounds}). */
@Mixin(ServerExplosion.class)
abstract class FarBlastMixin {
	@Inject(method = "explode", at = @At("HEAD"))
	private void jaymospowers$heardFar(CallbackInfoReturnable<Integer> cir) {
		FarSounds.explosion((ServerExplosion) (Object) this);
	}
}
