package com.jaymospowers.mixin;

import com.jaymospowers.armory.Bolts;
import java.util.function.Predicate;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Crossbows load crossbow bolts ({@link Bolts}), the plain vanilla one and the heavy one alike: what a crossbow takes held in a
 * hand, and what it takes from the pack, both gain every bolt. A bow never does (the bolts are not in the arrows tag).
 */
@Mixin(CrossbowItem.class)
abstract class CrossbowBoltsMixin {
	@Inject(method = "getSupportedHeldProjectiles", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$heldBolts(CallbackInfoReturnable<Predicate<ItemStack>> cir) {
		cir.setReturnValue(cir.getReturnValue().or(Bolts.IS_BOLT));
	}

	@Inject(method = "getAllSupportedProjectiles", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$packBolts(CallbackInfoReturnable<Predicate<ItemStack>> cir) {
		cir.setReturnValue(cir.getReturnValue().or(Bolts.IS_BOLT));
	}
}
