package vn.taczdof.port.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vn.persistentballistics.PersistentBallisticsMod;

/** A block placed where a shot-up one stood starts whole (Forge's BlockEvent.EntityPlaceEvent). */
@Mixin(BlockItem.class)
abstract class BlockPlacedMixin {
	@Inject(method = "place", at = @At("RETURN"))
	private void taczoverhaul$placed(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (cir.getReturnValue().consumesAction() && context.getLevel() instanceof ServerLevel level) {
			PersistentBallisticsMod.placed(level, context.getClickedPos());
		}
	}
}
