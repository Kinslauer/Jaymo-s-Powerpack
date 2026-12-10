package com.jaymoskitchen.client.compat.geckolib;

import com.geckolib.renderer.GeoEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How much bigger a GeckoLib renderer draws its model, asked when a body is measured from it (see RigMeasure). */
@Mixin(GeoEntityRenderer.class)
public interface GeoEntityRendererAccessor {
	@Accessor("scaleWidth")
	float jaymoskitchen$scaleWidth();

	@Accessor("scaleHeight")
	float jaymoskitchen$scaleHeight();
}
