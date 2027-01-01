package com.jaymospowers.test.flesh.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Test-only: a part's boxes and the parts hung from it. */
@Mixin(ModelPart.class)
public interface PartAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> flesh$cubes();

	@Accessor("children")
	Map<String, ModelPart> flesh$children();
}
