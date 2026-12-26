package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.incursion.Blows;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Any blast on the face of a world falling through deep space cracks it ({@link Blows#explosion}). */
@Mixin(ServerExplosion.class)
abstract class ZFighterFallingBlastMixin {
	@Inject(method = "explode", at = @At("HEAD"))
	private void jaymospowers$onAWorld(CallbackInfoReturnable<Integer> cir) {
		Blows.explosion((ServerExplosion) (Object) this);
	}
}
