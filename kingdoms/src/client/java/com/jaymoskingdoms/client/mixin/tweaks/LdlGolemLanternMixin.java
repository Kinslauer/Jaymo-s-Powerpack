package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.GolemGear;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A town golem's lantern lights the street about it ({@link GolemGear#lantern}): LambDynamicLights (optional; Lambda
 * License, nothing of it copied) works out how much light a living thing gives off from what it holds and wears, and the
 * golem's counts as well, as bright as the lantern block. Skipped when LambDynamicLights isn't there. The same hook as
 * Jaymo's Powers' own for worn lanterns.
 */
@Pseudo
@Mixin(targets = "dev.lambdaurora.lambdynlights.LambDynLights", remap = false)
abstract class LdlGolemLanternMixin {
	private static final int LANTERN = 15;

	@Inject(method = "getLivingEntityLuminanceFromItems", at = @At("RETURN"), cancellable = true, require = 0)
	private static void jaymoskingdoms$golemLantern(LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
		if (cir.getReturnValueI() < LANTERN && GolemGear.lantern(entity)) {
			cir.setReturnValue(LANTERN);
		}
	}
}
