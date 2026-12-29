package com.jaymospowers.baubles.rings.mixin;

import com.jaymospowers.baubles.rings.RingEffects;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The Anvil-Father's ring spares wear ({@link RingEffects#wear}). Graded and tinkered tools call the real method, so they are covered too. */
@Mixin(ItemStack.class)
abstract class RingItemStackMixin {
	@ModifyReturnValue(method = "processDurabilityChange", at = @At("RETURN"))
	private int jaymospowers$ringWear(int wear, int amount, ServerLevel level, @Nullable ServerPlayer player) {
		return RingEffects.wear(player, wear);
	}
}
