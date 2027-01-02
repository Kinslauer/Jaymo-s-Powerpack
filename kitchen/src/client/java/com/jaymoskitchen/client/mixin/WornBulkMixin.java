package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.WornBulk;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What a limp body wears is what's drawn on it after it: see {@link WornBulk}. */
@Mixin(SubmitNodeCollection.class)
abstract class WornBulkMixin {
	@Inject(method = "submitModel", at = @At("HEAD"), require = 0)
	private void jaymoskitchen$worn(Model<?> model, Object state, PoseStack pose, RenderType type, int light, int overlay, int colour, UvMapping uv, int outline,
		CallbackInfo ci) {
		WornBulk.model(model, state, pose, type.hasBlending());
	}

	@Inject(method = "submitItem", at = @At("HEAD"), require = 0)
	private void jaymoskitchen$hat(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, ItemQuads quads,
		ItemStackRenderState.FoilType foil, CallbackInfo ci) {
		if (context == ItemDisplayContext.GUI) {
			// (only what's carried on the back is drawn on a body as its picture)
			WornBulk.back(quads, pose);
		} else {
			WornBulk.item(quads, pose);
		}
	}
}
