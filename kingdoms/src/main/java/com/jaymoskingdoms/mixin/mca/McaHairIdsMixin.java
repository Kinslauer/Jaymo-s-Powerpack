package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.HairCuts;
import net.conczin.mca.resources.SkinVisualIds;
import net.conczin.mca.resources.data.skin.LayeredHair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * MCA knows our hair names ({@link HairCuts}): a cut style ({@code jaymoskingdoms:hair_cut/...}) is as good as the style
 * it was cut from, and a beard ({@code jaymoskingdoms:hair_beard/...}) as good as the bangs under it, or good alone. MCA
 * checks every villager's and player's hair when they're loaded and, finding a name it doesn't know, rolls them a new
 * head of hair: so every bearded man got new hair each time he was loaded or logged in (the server log's "Villagers
 * layered hair jaymoskingdoms:hair_beard/3/- does not exist!").
 */
@Mixin(SkinVisualIds.class)
abstract class McaHairIdsMixin {
	@Inject(method = "isHairLayer(Ljava/lang/String;Lnet/conczin/mca/resources/data/skin/LayeredHair$Category;)Z", at = @At("HEAD"),
		cancellable = true)
	private static void jaymoskingdoms$ours(String id, LayeredHair.Category category, CallbackInfoReturnable<Boolean> cir) {
		if (HairCuts.isCut(id)) {
			String original = HairCuts.original(id);
			cir.setReturnValue(original.isBlank() ? HairCuts.beardOf(id) >= 0 : SkinVisualIds.isHairLayer(original, category));
		}
	}
}
