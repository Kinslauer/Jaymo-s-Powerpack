package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.GolemLivery;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IronGolem.class)
abstract class GolemLiveryMixin {
	@Inject(method = "aiStep", at = @At("TAIL"))
	private void kingdoms$dress(CallbackInfo ci) {
		GolemLivery.update((IronGolem) (Object) this);
	}
}
