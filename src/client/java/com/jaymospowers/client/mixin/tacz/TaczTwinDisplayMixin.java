package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TwinGunsView;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the left hand's pistol is drawn, TaCZ finds that hand's own copy of the gun ({@link TwinGunsView}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.api.TimelessAPI", remap = false)
abstract class TaczTwinDisplayMixin {
	@Inject(method = "getGunDisplay(Lnet/minecraft/world/item/ItemStack;)Ljava/util/Optional;", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private static void jaymospowers$leftHands(ItemStack stack, CallbackInfoReturnable<Optional<?>> cir) {
		Object copy = TwinGunsView.standIn(stack);
		if (copy != null) {
			cir.setReturnValue(Optional.of(copy));
		}
	}
}
