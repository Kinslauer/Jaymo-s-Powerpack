package com.jaymospowers.client.bits.mixin;

import com.jaymospowers.client.bits.TooltipInspect;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class InspectItemModifierMixin {
	@ModifyReturnValue(method = "hasShiftDown", at = @At("RETURN"))
	private boolean jaymospowers$includeTooltipDetails(boolean held) {
		return held || TooltipInspect.collectingItem();
	}
}
