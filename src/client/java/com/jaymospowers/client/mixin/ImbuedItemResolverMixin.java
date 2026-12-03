package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fx.ImbuedItems;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A hand's item is marked with its holder's power light once its layers are resolved ({@link ImbuedItems}). */
@Mixin(ItemModelResolver.class)
abstract class ImbuedItemResolverMixin {
	@Inject(method = "appendItemLayers", at = @At("TAIL"), require = 0)
	private void jaymospowers$imbue(ItemStackRenderState output, ItemStack item, ItemDisplayContext context, Level level, ItemOwner owner, int seed,
		CallbackInfo ci) {
		int mode = ImbuedItems.modeFor(owner, item, context);
		if (mode != ImbuedItems.NONE) {
			ItemStackRenderStateAccessor state = (ItemStackRenderStateAccessor) output;
			ImbuedItems.mark(state.jaymospowers$layers(), state.jaymospowers$activeLayerCount(), mode);
		}
	}
}
