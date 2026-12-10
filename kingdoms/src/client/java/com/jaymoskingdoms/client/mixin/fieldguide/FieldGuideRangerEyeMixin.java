package com.jaymoskingdoms.client.mixin.fieldguide;

import com.evandev.fieldguide.client.scan.manager.FieldGuideScanManager;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A ranger's eye (Andy's pick): a Ranger scans with the naked eye out to
 * {@link com.jaymoskingdoms.fieldguide.FieldGuideTies#RANGER_EYE}, where everyone else needs a spyglass (worn or in hand).
 * Field Guide's own naked-eye scanning stays off for the pack, so this is the only way.
 */
@Mixin(value = FieldGuideScanManager.class, remap = false)
abstract class FieldGuideRangerEyeMixin {
	@Inject(method = "getScanDistance", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$rangerEye(Minecraft minecraft, CallbackInfoReturnable<Double> cir) {
		if (cir.getReturnValue() <= 0.0 && com.jaymoskingdoms.client.fieldguide.FieldGuideClientTies.rangerEye(minecraft)) {
			cir.setReturnValue(com.jaymoskingdoms.fieldguide.FieldGuideTies.RANGER_EYE);
		}
	}
}
