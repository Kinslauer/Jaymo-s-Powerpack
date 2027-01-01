package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TwinGunsView;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * With a pistol in each hand, each is held its own way (in toward the middle aimed, canted crouching), and the left one is
 * drawn right after the right one in your own view ({@link TwinGunsView}).
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.renderer.item.GunItemRendererWrapper", remap = false)
abstract class TaczTwinViewMixin {
	@Inject(method = "renderFirstPerson", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void jaymospowers$hold(LocalPlayer player, ItemStack stack, ItemDisplayContext context, PoseStack pose, @Coerce Object buffers,
		int light, float partialTick, CallbackInfo ci) {
		if (com.jaymospowers.client.armory.GunOnBack.shown()) {
			ci.cancel();
			return;
		}
		TwinGunsView.hold(player, pose, partialTick);
	}

	@Inject(method = "renderFirstPerson", at = @At("RETURN"), require = 0, remap = false)
	private void jaymospowers$leftPistol(LocalPlayer player, ItemStack stack, ItemDisplayContext context, PoseStack pose, @Coerce Object buffers,
		int light, float partialTick, CallbackInfo ci) {
		TwinGunsView.letGo(pose);
		TwinGunsView.afterRight(this, player, pose, buffers, light, partialTick);
	}
}
