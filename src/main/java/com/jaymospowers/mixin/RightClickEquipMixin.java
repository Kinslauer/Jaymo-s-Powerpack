package com.jaymospowers.mixin;

import com.jaymospowers.baubles.RightClickEquip;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A right-click on something wearable in the survival inventory or the bauble screen puts it on ({@link RightClickEquip})
 * instead of picking up half the stack; on both sides, as the click itself runs on both.
 */
@Mixin(AbstractContainerMenu.class)
abstract class RightClickEquipMixin {
	@Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$rightClickEquip(int index, int button, ContainerInput input, Player player, CallbackInfo ci) {
		if (RightClickEquip.clicked((AbstractContainerMenu)(Object)this, index, button, input, player)) {
			ci.cancel();
		}
	}
}
