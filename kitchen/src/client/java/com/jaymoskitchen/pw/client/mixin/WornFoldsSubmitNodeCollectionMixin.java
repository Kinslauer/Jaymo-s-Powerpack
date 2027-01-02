package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.WornFolds;
import com.jaymoskitchen.pw.client.WornView;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What a piece of armour is drawn as, for {@link WornFolds}. */
@Mixin(SubmitNodeCollection.class)
abstract class WornFoldsSubmitNodeCollectionMixin {
	/** What takes its pose from the body's model is drawn as a body of its own ({@link WornView}). Before it's looked at below. */
	@ModifyVariable(method = "submitModel", at = @At("HEAD"), argsOnly = true, require = 0)
	private Model<?> jaymoskitchen$asBody(Model<?> model, @Local(argsOnly = true) Object state) {
		return WornView.of(model, state);
	}

	@Inject(method = "submitModel", at = @At("HEAD"), require = 0)
	private void jaymoskitchen$model(Model<?> model, Object state, PoseStack poses, RenderType type, int light, int overlay, int colour, UvMapping uv, int outline,
		CallbackInfo ci) {
		WornFolds.model(model, state);
	}

	@Inject(method = "submitCustomGeometry", at = @At("HEAD"), require = 0)
	private void jaymoskitchen$raw(CallbackInfo ci) {
		WornFolds.raw();
	}
}
