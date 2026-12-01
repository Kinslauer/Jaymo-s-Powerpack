package com.jaymospowers.client.mixin.interactic;

import com.jaymospowers.client.GroundTooltip;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** {@link GroundTooltip}. Applied late, so the lines other mods add (Fabric's tooltip event) are in by then. */
@Mixin(value = ItemStack.class, priority = 2000)
abstract class GroundTooltipItemStackMixin {
	@ModifyReturnValue(method = "getTooltipLines", at = @At("RETURN"))
	private List<Component> jaymospowers$shortOnTheGround(List<Component> lines) {
		return GroundTooltip.shorten(lines);
	}
}
