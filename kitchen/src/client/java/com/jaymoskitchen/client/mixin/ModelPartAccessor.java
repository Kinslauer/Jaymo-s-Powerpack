package com.jaymoskitchen.client.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** (0.5.40) A model's parts by name and their boxes, so a dead body's loose parts can hang (see LooseParts). */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
	@Accessor("children")
	Map<String, ModelPart> jaymoskitchen$children();

	@Accessor("cubes")
	List<ModelPart.Cube> jaymoskitchen$cubes();

	/** (Ragdoll Deaths' knees, see LimbSplitter) a limb gets its two halves as extra children. */
	@Accessor("children")
	@Mutable
	void jaymoskitchen$setChildren(Map<String, ModelPart> children);

	/** A long coat's box, cut short for one draw (see RobeHem). */
	@Accessor("cubes")
	@Mutable
	void jaymoskitchen$putCubes(List<ModelPart.Cube> cubes);
}
