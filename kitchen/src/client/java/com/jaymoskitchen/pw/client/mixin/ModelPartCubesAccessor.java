package com.jaymoskitchen.pw.client.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** (0.17.18) A leg's boxes, swapped for bent ones while it is drawn on one knee (see KneeBend). */
@Mixin(ModelPart.class)
public interface ModelPartCubesAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> jaymoskitchen$cubes();

	@Mutable
	@Accessor("cubes")
	void jaymoskitchen$setCubes(List<ModelPart.Cube> cubes);

	@Accessor("children")
	Map<String, ModelPart> jaymoskitchen$children();
}
