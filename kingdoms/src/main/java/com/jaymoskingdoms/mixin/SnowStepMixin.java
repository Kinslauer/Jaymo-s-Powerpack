package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.disasters.SnowSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's steps on snow crunch and squeak ({@link SnowSounds#step}) instead of the game's snow step. */
@Mixin(Entity.class)
abstract class SnowStepMixin {
	@Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$snowStep(BlockPos pos, BlockState state, CallbackInfo ci) {
		if (SnowSounds.step((Entity)(Object)this, pos, state)) {
			ci.cancel();
		}
	}
}
