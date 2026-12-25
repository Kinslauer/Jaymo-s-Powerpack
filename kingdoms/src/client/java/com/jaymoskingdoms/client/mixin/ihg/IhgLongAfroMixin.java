package com.jaymoskingdoms.client.mixin.ihg;

import de.immersivehairgrowth.client.JsonHairModel;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Immersive Hair Growth never sways a loose afro: its own are a ball on the head. Ours at lengths 6 to 8
 * ({@code tools/gen_long_hair.py}) grow locks down the back, which would stand out stiff behind a bowed head, so they get
 * the strands its long straight and wavy hair has (the crown isn't a strand and stays put).
 */
@Mixin(JsonHairModel.class)
abstract class IhgLongAfroMixin {
	@Shadow
	private static void setupStrands(List<?> quads) {
		throw new AssertionError();
	}

	@Inject(method = "setupPhysics", at = @At("TAIL"))
	private static void jaymoskingdoms$longAfro(String modelName, List<?> quads, CallbackInfo ci) {
		if (modelName.equals("afro_6") || modelName.equals("afro_7") || modelName.equals("afro_8")) {
			setupStrands(quads);
		}
	}
}
