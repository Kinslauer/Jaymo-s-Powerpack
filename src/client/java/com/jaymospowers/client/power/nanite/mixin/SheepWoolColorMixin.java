package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.state.SheepRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The wool color a nanite sheep's render state was given (see SheepWoolMixin), instead of its dye's. */
@Mixin(SheepRenderState.class)
public abstract class SheepWoolColorMixin {
	@Inject(method = "getWoolColor", at = @At("HEAD"), cancellable = true)
	private void nanotech$woolColor(final CallbackInfoReturnable<Integer> cir) {
		final Integer wool = ((FabricRenderState) (Object) this).getData(CloudRegistry.WOOL);
		if (wool != null) {
			cir.setReturnValue(wool);
		}
	}
}
