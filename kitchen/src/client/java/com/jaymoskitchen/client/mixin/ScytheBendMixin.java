package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.ScytheLimbs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The suit bent by our folds turns about the middle of each limb, where the limb inside it does ({@link ScytheLimbs#middle}). Nothing without the Dark Scythe. */
@Pseudo
@Mixin(targets = "com.wope.armorrebalance.core.client.Bend", remap = false)
abstract class ScytheBendMixin {
	@ModifyArg(method = "cut(FF)Lcom/wope/armorrebalance/core/client/Cut$Bend;",
		at = @At(value = "INVOKE", target = "Lcom/wope/armorrebalance/core/client/Cut$Bend;<init>(FFF)V"), index = 2, require = 0)
	private static float jaymoskitchen$middle(float angle, float joint, float edge) {
		return ScytheLimbs.middle(angle) ? 0.0F : edge;
	}
}
