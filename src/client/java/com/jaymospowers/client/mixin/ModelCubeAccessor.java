package com.jaymospowers.client.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A box's faces swapped for a cut set of another length while a cut body is drawn ({@code Halves}), and put back after. */
@Mixin(ModelPart.Cube.class)
public interface ModelCubeAccessor {
	@Mutable
	@Accessor("polygons")
	void jaymospowers$setPolygons(ModelPart.Polygon[] polygons);
}
