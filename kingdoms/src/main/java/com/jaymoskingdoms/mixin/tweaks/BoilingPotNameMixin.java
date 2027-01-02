package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.blossomland.ShoreThings;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SmokerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A boiling pot is a smoker underneath; its screen is headed with its own name, not "Smoker". */
@Mixin(SmokerBlockEntity.class)
public abstract class BoilingPotNameMixin {
	@Inject(method = "getDefaultName", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$boilingPot(CallbackInfoReturnable<Component> cir) {
		if (((BlockEntity)(Object)this).getBlockState().is(ShoreThings.BOILING_POT)) {
			cir.setReturnValue(Component.translatable("container.jaymoskingdoms.boiling_pot"));
		}
	}
}
