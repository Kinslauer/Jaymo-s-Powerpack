package com.jaymospowers.client.baubles.trinkets;

import eu.pb4.trinkets.impl.client.TrinketScreen;
import eu.pb4.trinkets.impl.slots.TrinketSlot;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-12-09): "what is that box still doing there?" Trinkets Updated draws a side panel left of the inventory for
 * its slots whenever the player has any Trinkets slot at all, hidden ones included. Every slot it holds for us is hidden
 * (the baubles are worn in our own panel; Spell Engine's and Friends &amp; Foes' slots are turned off), so it drew an empty
 * bevelled frame with a see-through middle beside the helmet slot. Here the panel, its click area and its exclusion area
 * are skipped while it has no slot to show; if a mod adds a visible Trinkets slot, the panel is drawn as usual.
 */
@Pseudo
@Mixin(targets = "eu.pb4.trinkets.impl.client.slot.sidebar.SidebarTrinketScreenManager", remap = false)
abstract class EmptyTrinketSidebarMixin {
	@Inject(method = "drawBackground", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noEmptyFrame(TrinketScreen screen, GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (empty(screen)) {
			ci.cancel();
		}
	}

	@Inject(method = "drawForeground", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noEmptyFront(TrinketScreen screen, GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (empty(screen)) {
			ci.cancel();
		}
	}

	@Inject(method = "isClickInsideTrinketBounds", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noEmptyClicks(TrinketScreen screen, double x, double y, CallbackInfoReturnable<Boolean> cir) {
		if (empty(screen)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "getExclusionAreas", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noEmptyArea(TrinketScreen screen, CallbackInfoReturnable<List<Rect2i>> cir) {
		if (empty(screen)) {
			cir.setReturnValue(List.of());
		}
	}

	/** True when none of the screen's Trinkets slots is one Trinkets would show (all hidden, or none at all). */
	private static boolean empty(TrinketScreen screen) {
		if (!(screen instanceof AbstractContainerScreen<?> container)) {
			return false;
		}
		for (Slot slot : container.getMenu().slots) {
			if (slot instanceof TrinketSlot trinket && !trinket.getType().isHidden()) {
				return false;
			}
		}
		return true;
	}
}
