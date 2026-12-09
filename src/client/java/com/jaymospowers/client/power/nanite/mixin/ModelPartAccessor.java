package com.jaymospowers.client.power.nanite.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lets the voxel renderer walk a model's boxes the same way vanilla draws them,
 * including the visible / skipDraw checks that ModelPart.visit() skips.
 */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> nanotech$getCubes();

	@Accessor("children")
	Map<String, ModelPart> nanotech$getChildren();
}
