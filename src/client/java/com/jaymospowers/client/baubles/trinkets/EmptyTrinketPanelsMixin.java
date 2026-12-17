package com.jaymospowers.client.baubles.trinkets;

import eu.pb4.trinkets.impl.client.TrinketScreen;
import eu.pb4.trinkets.impl.client.TrinketsClient;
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
 * Andy (2026-12-09): "what is that box still doing there?" Trinkets Updated lays its slot groups out round the inventory
 * whenever the player has any Trinkets slot at all, hidden ones included. Every slot it holds for us is hidden (the
 * baubles are worn in our own panel; Spell Engine's and Friends &amp; Foes' slots are turned off), so it drew an empty
 * bevelled frame beside the helmet slot, in its flat sidebar and in its classic layout alike.
 *
 * <p>Andy (2026-12-17, a clip): the Trash Slot "doesn't let you insert items over the png". In the classic layout (Trinkets'
 * default) a fourth group with no place of its own goes in a column left of the inventory, level with the helmet: right
 * under the Trash Slot. Its slots are hidden, but the mouse over that spot still made it the open group, and while a group
 * is open Trinkets says the mouse is over no other slot, so a drop on the trash can landed nowhere except on its outer
 * pixel. Here both layouts' panels, their click areas, their exclusion areas and their mouse tracking (which opens a group)
 * are skipped while the screen has no Trinkets slot to show; if a mod adds a visible Trinkets slot, they work as usual.
 */
@Pseudo
@Mixin(targets = {"eu.pb4.trinkets.impl.client.slot.sidebar.SidebarTrinketScreenManager",
	"eu.pb4.trinkets.impl.client.slot.legacy.LegacyTrinketScreenManager"}, remap = false)
abstract class EmptyTrinketPanelsMixin {
	@Inject(method = "update", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$noEmptyGroups(TrinketScreen screen, float mouseX, float mouseY, CallbackInfo ci) {
		if (empty(screen)) {
			// (no group of hidden slots opens under the mouse, so every other slot keeps its hover and clicks)
			TrinketsClient.activeGroup = null;
			TrinketsClient.activeType = null;
			ci.cancel();
		}
	}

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
