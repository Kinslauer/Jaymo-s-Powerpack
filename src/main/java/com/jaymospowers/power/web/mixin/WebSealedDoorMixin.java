package com.jaymospowers.power.web.mixin;

import com.jaymospowers.power.web.WebSeals;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A door webbed shut (or open) stays so for villagers and anything else that would work it ({@link WebSeals}). */
@Mixin(DoorBlock.class)
abstract class WebSealedDoorMixin {
	@Inject(method = "setOpen", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$webbed(Entity entity, Level level, BlockState state, BlockPos pos, boolean open, CallbackInfo ci) {
		if (WebSeals.at(level, pos) != null) {
			ci.cancel();
		}
	}
}
