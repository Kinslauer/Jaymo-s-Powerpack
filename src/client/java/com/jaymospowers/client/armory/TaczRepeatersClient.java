package com.jaymospowers.client.armory;

import com.jaymospowers.armory.Cyclebow;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.armory.TaczRepeaters;
import java.util.List;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import slimeknights.mantle.client.TooltipKey;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

/**
 * The repeaters' tooltips on TaCZ ({@link TaczRepeaters}): the bolts in them, the next first (as the cyclebow's always
 * showed), and a box crossbow's forged parts as the Tinker Station shows them (materials, traits, durability, its numbers).
 */
public final class TaczRepeatersClient {
	private TaczRepeatersClient() {
	}

	public static void register() {
		if (!TaczGuns.LOADED) {
			return;
		}
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (stack.isEmpty() || !TaczRepeaters.repeater(stack)) {
				return;
			}
			List<ItemStackTemplate> bolts = stack.getOrDefault(TaczRepeaters.BOLTS, List.of());
			Cyclebow.describe(bolts, lines::add);
			ItemStack forged = TaczRepeaters.forged(stack);
			if (forged.getItem() instanceof IModifiableDisplay tool) {
				lines.addAll(tool.getStatInformation(ToolStack.from(forged), Minecraft.getInstance().player, new ArrayList<>(), TooltipKey.NORMAL, flag));
			}
		});
	}
}
