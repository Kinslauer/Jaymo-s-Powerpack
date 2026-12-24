package com.jaymoskingdoms.mixin.aircraft;

import com.jaymoskingdoms.AircraftCompat;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Immersive Aircraft's creative tab shows the gyrodyne, not the biplane the pack cuts ({@link AircraftCompat}). */
@Mixin(targets = "immersive_aircraft.ItemGroups")
abstract class AircraftTabIconMixin {
	@Inject(method = "getIcon", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$gyrodyne(CallbackInfoReturnable<ItemStack> cir) {
		cir.setReturnValue(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(AircraftCompat.MOD, "gyrodyne")).getDefaultInstance());
	}
}
