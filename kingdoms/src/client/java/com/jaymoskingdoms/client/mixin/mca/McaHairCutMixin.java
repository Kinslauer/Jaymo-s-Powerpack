package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.hair.HairCutTextures;
import net.conczin.mca.client.render.layer.VillagerLayer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * MCA draws a layer only if its texture is in the resource packs; hair we cut shorter ({@code HairGrowth}) isn't, so it is
 * made here the first time it is asked for ({@link HairCutTextures}).
 */
@Mixin(VillagerLayer.class)
abstract class McaHairCutMixin {
	@Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$hairCut(Identifier texture, CallbackInfoReturnable<Boolean> cir) {
		if (texture != null && HairCutTextures.ours(texture)) {
			cir.setReturnValue(HairCutTextures.ready(texture));
		}
	}
}
