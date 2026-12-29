package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Staging;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One of a cutscene's cast ({@link Staging}) does what the scene says and nothing of its own: its goals, its brain and its
 * steering don't run while it's on. Kept in memory only, so nothing saved is ever left without a mind.
 */
@Mixin(Mob.class)
abstract class SceneHoldMixin {
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$onStage(CallbackInfo ci) {
		if (Staging.held((Mob)(Object)this)) {
			((Mob)(Object)this).setZza(0.0F);
			((Mob)(Object)this).setXxa(0.0F);
			ci.cancel();
		}
	}
}
