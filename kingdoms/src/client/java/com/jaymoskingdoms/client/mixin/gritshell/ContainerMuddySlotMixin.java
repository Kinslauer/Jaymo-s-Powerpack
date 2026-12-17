package com.jaymoskingdoms.client.mixin.gritshell;

import com.jaymoskingdoms.client.gritshell.GritshellClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mud over the slots of your own inventory the gritshell's mud mucked up, in every container screen. */
@Mixin(AbstractContainerScreen.class)
abstract class ContainerMuddySlotMixin {
	@Inject(method = "extractSlot", at = @At("TAIL"))
	private void jaymoskingdoms$mud(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !(slot.container instanceof Inventory)) {
			return;
		}
		GritshellClient.slotOverlay(graphics, player, slot);
	}
}
