package com.jaymospowers.power.web.mixin;

import com.jaymospowers.power.web.reef.ReefHunger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A block put down on the Black Reef is remembered, so the Reef can eat it ({@link ReefHunger}). */
@Mixin(BlockItem.class)
abstract class ReefLaidMixin {
	@Inject(method = "place", at = @At("RETURN"))
	private void jaymospowers$laid(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (context.getLevel() instanceof ServerLevel level && cir.getReturnValue().consumesAction()) {
			ReefHunger.laid(level, context.getClickedPos());
		}
	}
}
