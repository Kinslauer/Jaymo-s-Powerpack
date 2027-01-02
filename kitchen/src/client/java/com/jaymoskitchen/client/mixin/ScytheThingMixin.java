package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.ragdoll.ScytheHeld;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Where the Dark Scythe of a limp body is drawn ({@link ScytheHeld#draws}). Nothing without that mod. */
@Pseudo
@Mixin(targets = "com.wope.armorrebalance.core.client.Things", remap = false)
abstract class ScytheThingMixin {
	@Inject(method = "draw", at = @At("HEAD"), require = 0)
	private static void jaymoskitchen$inTheHand(ItemStack stack, @Coerce Object shape, LivingEntity who, PoseStack pose, @Coerce Object buffers, int light,
		int overlay, CallbackInfo ci) {
		ScytheHeld.draws(who, pose);
	}
}
