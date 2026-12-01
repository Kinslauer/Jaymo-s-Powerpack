package com.jaymospowers.mixin;

import com.jaymospowers.ground.BonfireBlock;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A log or a rock put down may finish a bonfire ({@link BonfireBlock#tryForm}). */
@Mixin(BlockItem.class)
abstract class BonfirePlaceMixin {
	@Inject(method = "place", at = @At("RETURN"))
	private void jaymospowers$bonfire(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (!context.getLevel().isClientSide() && cir.getReturnValue().consumesAction()
			&& BonfireBlock.partOf(context.getLevel().getBlockState(context.getClickedPos()))) {
			BonfireBlock.tryForm(context.getLevel(), context.getClickedPos());
		}
	}
}
