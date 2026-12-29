package com.jaymospowers.client.trashslot.mixin;

import com.jaymospowers.client.EdgeTab;
import com.jaymospowers.client.IcyRiderTab;
import com.jaymospowers.client.mixin.ContainerScreenAccessor;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.blay09.mods.trashslot.api.layout.SlotVisual;
import net.blay09.mods.trashslot.client.ContainerSettings;
import net.blay09.mods.trashslot.client.gui.TrashSlotComponent;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Trash Slot at its starting place on the survival inventory, the left edge beside the helmet, is one of our edge tabs
 * ({@link EdgeTab}): the same size, look and column as the powers tab under it (Andy, 2026-12-29: "the trash icon is out of
 * place with the rest of the icons ... standardize the icons"). Its place, its frame and the area its mouse checks use all
 * come from the one rectangle. Dragged to another edge, or on any other screen, it keeps its own frame.
 */
@Mixin(value = TrashSlotComponent.class, remap = false)
abstract class TrashTabMixin {
	/** The snap at the left edge's top (Kitchen's {@code TrashSlotLayouts} starts it there). */
	@Unique
	private static final String JAYMOSPOWERS$SPOT = "left_top";

	@Shadow
	@Final
	private AbstractContainerScreen<?> screen;
	@Shadow
	@Final
	private ContainerSettings settings;
	@Unique
	private boolean jaymospowers$lit;

	@Unique
	private boolean jaymospowers$tab() {
		Identifier snap = this.settings.getSnap();
		return snap != null && snap.getPath().equals(JAYMOSPOWERS$SPOT) && this.screen instanceof InventoryScreen;
	}

	@ModifyReturnValue(method = "getAbsoluteSlotX", at = @At("RETURN"))
	private int jaymospowers$tabX(int x) {
		return this.jaymospowers$tab() ? ((ContainerScreenAccessor)this.screen).jaymospowers$leftPos() - EdgeTab.OUT + EdgeTab.ICON_X : x;
	}

	@ModifyReturnValue(method = "getAbsoluteSlotY", at = @At("RETURN"))
	private int jaymospowers$tabY(int y) {
		return this.jaymospowers$tab()
			? ((ContainerScreenAccessor)this.screen).jaymospowers$topPos() + EdgeTab.DOWN + IcyRiderTab.shift(this.screen) + EdgeTab.ICON_Y : y;
	}

	@WrapOperation(method = {"isInside", "update", "drawBackground", "getRectangle"},
		at = @At(value = "INVOKE", target = "Lnet/blay09/mods/trashslot/api/layout/SlotVisual;getBounds(II)Lnet/minecraft/client/renderer/Rect2i;"))
	private Rect2i jaymospowers$tabBounds(SlotVisual visual, int slotX, int slotY, Operation<Rect2i> original) {
		// (up to the inventory's edge, not over it: the last column is only drawn there)
		return this.jaymospowers$tab() ? new Rect2i(slotX - EdgeTab.ICON_X, slotY - EdgeTab.ICON_Y, EdgeTab.OUT, EdgeTab.H)
			: original.call(visual, slotX, slotY);
	}

	@Inject(method = "update", at = @At("HEAD"))
	private void jaymospowers$hover(int mouseX, int mouseY, CallbackInfo ci) {
		this.jaymospowers$lit = ((TrashSlotComponent)(Object)this).isInside(mouseX, mouseY);
	}

	@WrapOperation(method = "drawBackground", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private void jaymospowers$tabFrame(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h,
		Operation<Void> original) {
		if (this.jaymospowers$tab()) {
			EdgeTab.draw(graphics, x, y, this.jaymospowers$lit);
		} else {
			original.call(graphics, pipeline, sprite, x, y, w, h);
		}
	}
}
