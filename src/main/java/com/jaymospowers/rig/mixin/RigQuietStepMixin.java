package com.jaymospowers.rig.mixin;

import com.jaymospowers.rig.RigWoven;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A whole Woven Rig ({@link RigWoven}) makes no footsteps. */
@Mixin(Player.class)
abstract class RigQuietStepMixin {
	@Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$wovenSteps(BlockPos pos, BlockState state, CallbackInfo ci) {
		if (RigWoven.woven((Player)(Object)this)) {
			ci.cancel();
		}
	}
}
