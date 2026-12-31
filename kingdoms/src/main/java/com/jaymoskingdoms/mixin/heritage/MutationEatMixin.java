package com.jaymoskingdoms.mixin.heritage;

import com.jaymoskingdoms.world.hunters.MutationGifts;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A beast's meat feeds more, and a necrotic body's raw meat heals ({@link MutationGifts#ate}). */
@Mixin(ItemStack.class)
abstract class MutationEatMixin {
	@Inject(method = "finishUsingItem", at = @At("HEAD"))
	private void jaymoskingdoms$mutatedMeals(Level level, LivingEntity entity, CallbackInfoReturnable<ItemStack> cir) {
		if (entity instanceof ServerPlayer player) {
			MutationGifts.ate(player, (ItemStack) (Object) this);
			com.jaymoskingdoms.HeritagePhysiology.drank(player, (ItemStack) (Object) this);
		}
	}
}
