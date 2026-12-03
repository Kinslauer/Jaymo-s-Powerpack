package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideEdge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A Darktide user's katanas, knives and tridents wear slower in their hands ({@link DarktideEdge#wear}). */
@Mixin(ItemStack.class)
abstract class DarktideEdgeWearMixin {
	@Inject(method = "processDurabilityChange", at = @At("RETURN"), cancellable = true, require = 0)
	private void jaymospowers$slowWear(int amount, ServerLevel level, @Nullable ServerPlayer player, CallbackInfoReturnable<Integer> cir) {
		if (player != null && cir.getReturnValueI() > 0) {
			cir.setReturnValue(DarktideEdge.wear(player, (ItemStack) (Object) this, cir.getReturnValueI()));
		}
	}
}
