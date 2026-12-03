package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fx.ImbuedItems;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.special.TridentSpecialRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A trident in a Darktide user's (or an Arsenal's) hand takes the power's glint in place of the shine ({@link ImbuedItems}). */
@Mixin(TridentSpecialRenderer.class)
abstract class ImbuedTridentMixin {
	@Redirect(method = "submit", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/rendertype/RenderTypes;entitySolidGlint(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;"),
		require = 0)
	private RenderType jaymospowers$imbuedGlint(Identifier texture) {
		return ImbuedItems.entityGlint(texture);
	}
}
