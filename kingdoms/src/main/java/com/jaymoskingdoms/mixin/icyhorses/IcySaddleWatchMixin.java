package com.jaymoskingdoms.mixin.icyhorses;

import icy.betterhorses.net.IHorseData;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps Icy's hitched horse cart attached under any Kingdoms or vanilla saddle (not just Icy's upgraded saddle),
 * dropping the cart only when the horse's saddle itself is removed.
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.feature.SaddleWatch", remap = false)
abstract class IcySaddleWatchMixin {
	@Shadow
	private boolean hadUpgradedSaddle;

	@Inject(method = "tick(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$watchAnySaddle(AbstractHorse horse, IHorseData data, CallbackInfo ci) {
		if (!horse.level().isClientSide() && !horse.isRemoved()) {
			boolean saddled = horse.isSaddled();
			if (this.hadUpgradedSaddle && !saddled) {
				data.bh_onUpgradedSaddleRemoved(ItemStack.EMPTY);
			}
			this.hadUpgradedSaddle = saddled;
		}
		ci.cancel();
	}

	@Inject(method = "onLoad(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$loadAnySaddle(AbstractHorse horse, IHorseData data, CallbackInfo ci) {
		this.hadUpgradedSaddle = horse.isSaddled();
		ci.cancel();
	}

	@Inject(method = "onInventoryChanged(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Licy/betterhorses/net/IHorseData;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$changeAnySaddle(AbstractHorse horse, IHorseData data, CallbackInfo ci) {
		this.hadUpgradedSaddle = horse.isSaddled();
		ci.cancel();
	}
}
