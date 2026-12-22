package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.look.SheepWool;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.renderer.entity.SheepRenderer;
import net.minecraft.client.renderer.entity.state.SheepRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.sheep.Sheep;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A nanite sheep's wool, the color of the ground under it (see SheepWool; the color is handed to the wool through
 * SheepWoolColorMixin), and a hiding one's head down, as if grazing.
 */
@Mixin(SheepRenderer.class)
public abstract class SheepWoolMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/sheep/Sheep;Lnet/minecraft/client/renderer/entity/state/SheepRenderState;F)V",
		at = @At("TAIL"))
	private void nanotech$wool(final Sheep sheep, final SheepRenderState state, final float partialTick, final CallbackInfo ci) {
		((FabricRenderState) state).setData(CloudRegistry.WOOL, SheepWool.color(sheep));
		if (SheepWool.hiding(sheep)) {
			// head down as if grazing, chewing a little, slowly
			state.headEatPositionScale = 1.0F;
			state.headEatAngleScale = Mth.PI / 5.0F + 0.08F * Mth.sin((sheep.tickCount + partialTick) * 0.3F);
		}
	}
}
