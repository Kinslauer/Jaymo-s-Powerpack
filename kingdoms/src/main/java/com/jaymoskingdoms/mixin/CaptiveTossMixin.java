package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.PrisonTalk;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A player in a camp's chains who sneaks and drops what they hold tosses it to a fellow captive in the same chains
 * ({@link PrisonTalk#tossed}).
 */
@Mixin(ServerPlayer.class)
abstract class CaptiveTossMixin {
	@Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
		at = @At("RETURN"))
	private void jaymoskingdoms$toss(ItemStack stack, boolean randomly, Prediction prediction, CallbackInfoReturnable<ItemEntity> cir) {
		ServerPlayer self = (ServerPlayer) (Object) this;
		ItemEntity item = cir.getReturnValue();
		if (item != null && !randomly && self.isAlive() && self.isShiftKeyDown()) {
			PrisonTalk.tossed(self, item);
		}
	}
}
