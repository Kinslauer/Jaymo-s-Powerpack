package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fx.ImbuedItems;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A layer of a hand's item marked with a power's light ({@link ImbuedItems}): its quads are drawn with that light's
 * glint in place of the shine (and always with it, enchanted or not), darkened for the void and for ink; a special
 * model (a trident) is drawn with the glint on and {@link ImbuedItems#special} set around it.
 */
@Mixin(ItemStackRenderState.LayerRenderState.class)
abstract class ImbuedItemLayerMixin implements ImbuedItems.Layer {
	private static final String SUBMIT_ITEM = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitItem(Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/world/item/ItemDisplayContext;III[ILnet/minecraft/client/resources/model/geometry/ItemQuads;"
		+ "Lnet/minecraft/client/renderer/item/ItemStackRenderState$FoilType;)V";
	private static final String SUBMIT_SPECIAL = "Lnet/minecraft/client/renderer/special/SpecialModelRenderer;submit(Ljava/lang/Object;"
		+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IIZI)V";

	@Unique
	private int jaymospowers$imbue;

	@Override
	public void jaymospowers$setImbue(int mode) {
		this.jaymospowers$imbue = mode;
	}

	@Override
	public int jaymospowers$imbue() {
		return this.jaymospowers$imbue;
	}

	@Inject(method = "clear", at = @At("HEAD"))
	private void jaymospowers$clearImbue(CallbackInfo ci) {
		this.jaymospowers$imbue = ImbuedItems.NONE;
	}

	@ModifyArg(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_ITEM), index = 2, require = 0)
	private int jaymospowers$imbuedLight(int light) {
		return ImbuedItems.light(this.jaymospowers$imbue, light);
	}

	@ModifyArg(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_ITEM), index = 6, require = 0)
	private ItemQuads jaymospowers$imbuedQuads(ItemQuads quads) {
		return ImbuedItems.quads(quads, this.jaymospowers$imbue);
	}

	@ModifyArg(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_ITEM), index = 7, require = 0)
	private ItemStackRenderState.FoilType jaymospowers$imbuedFoil(ItemStackRenderState.FoilType foil) {
		return this.jaymospowers$imbue != ImbuedItems.NONE ? ItemStackRenderState.FoilType.STANDARD : foil;
	}

	@ModifyArg(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_SPECIAL), index = 3, require = 0)
	private int jaymospowers$imbuedSpecialLight(int light) {
		return ImbuedItems.light(this.jaymospowers$imbue, light);
	}

	@ModifyArg(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_SPECIAL), index = 5, require = 0)
	private boolean jaymospowers$imbuedSpecialFoil(boolean foil) {
		return foil || this.jaymospowers$imbue != ImbuedItems.NONE;
	}

	@Inject(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_SPECIAL), require = 0)
	private void jaymospowers$specialOn(CallbackInfo ci) {
		ImbuedItems.special(this.jaymospowers$imbue);
	}

	@Inject(method = "submit", at = @At(value = "INVOKE", target = SUBMIT_SPECIAL, shift = At.Shift.AFTER), require = 0)
	private void jaymospowers$specialOff(CallbackInfo ci) {
		ImbuedItems.special(ImbuedItems.NONE);
	}
}
