package com.jaymospowers.client.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What an item is about to be drawn with, and in which hand (see HeldLine). */
@Mixin(ItemStackRenderState.class)
public interface ItemStateLayersAccessor {
	@Accessor("layers")
	ItemStackRenderState.LayerRenderState[] jaymospowers$layers();

	@Accessor("activeLayerCount")
	int jaymospowers$count();

	@Accessor("displayContext")
	ItemDisplayContext jaymospowers$context();
}
