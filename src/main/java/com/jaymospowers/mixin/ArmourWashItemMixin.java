package com.jaymospowers.mixin;

import com.jaymospowers.core.wet.ArmourWashing;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Washing a piece of armour in water ({@link ArmourWashing}) is a held use, scrubbed like a rag. */
@Mixin(Item.class)
abstract class ArmourWashItemMixin {
	@Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$washHeld(ItemStack stack, LivingEntity user, CallbackInfoReturnable<Integer> cir) {
		if (user instanceof Player && ArmourWashing.washable(stack)) {
			cir.setReturnValue(ArmourWashing.USE_TICKS);
		}
	}

	@Inject(method = "getUseAnimation", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$washScrub(ItemStack stack, CallbackInfoReturnable<ItemUseAnimation> cir) {
		if (ArmourWashing.washable(stack)) {
			cir.setReturnValue(ItemUseAnimation.BRUSH);
		}
	}

	@Inject(method = "onUseTick", at = @At("HEAD"))
	private void jaymospowers$washDip(Level level, LivingEntity user, ItemStack stack, int ticksRemaining, CallbackInfo ci) {
		if (ArmourWashing.washable(stack)) {
			ArmourWashing.washTick(level, user, stack);
		}
	}
}
