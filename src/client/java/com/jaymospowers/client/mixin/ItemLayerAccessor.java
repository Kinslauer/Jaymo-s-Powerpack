package com.jaymospowers.client.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How a held item's model is turned in the hand, and whether something else draws it (see HeldLine). */
@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface ItemLayerAccessor {
	@Accessor("itemTransform")
	ItemTransform jaymospowers$transform();

	@Accessor("localTransform")
	org.joml.Matrix4f jaymospowers$local();

	/** The corners of its model. */
	@Accessor("extents")
	java.util.function.Supplier<org.joml.Vector3fc[]> jaymospowers$extents();

	@Accessor("specialRenderer")
	@Nullable SpecialModelRenderer<Object> jaymospowers$special();
}
