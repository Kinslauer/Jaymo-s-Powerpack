package com.jaymoskingdoms.client.mixin.mca;

import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A part's own boxes, for {@code FigureDrawLog}. */
@Mixin(ModelPart.class)
public interface McaPartCubesAccessor {
	@Accessor("cubes")
	List<ModelPart.Cube> jaymoskingdoms$cubes();
}
