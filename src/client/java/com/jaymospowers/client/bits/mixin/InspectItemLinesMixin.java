package com.jaymospowers.client.bits.mixin;

import com.jaymospowers.client.bits.TooltipInspect;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = ItemStack.class, priority = 2000)
abstract class InspectItemLinesMixin {
	@WrapMethod(method = "getTooltipLines")
	private List<Component> jaymospowers$collectDetails(Item.TooltipContext context, Player player, TooltipFlag flag,
			Operation<List<Component>> original) {
		Minecraft client = Minecraft.getInstance();
		if (!client.isSameThread() || !TooltipInspect.collectingScreenTooltip()) {
			return original.call(context, player, flag);
		}
		TooltipInspect.beginItem();
		try {
			return original.call(context, player, flag);
		} finally {
			TooltipInspect.endItem();
		}
	}
}
