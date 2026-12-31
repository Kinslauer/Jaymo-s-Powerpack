package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wet.PuddlesClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Puddles are told when a block they lie on or in changes, and when snow melts (see {@link PuddlesClient}). */
@Mixin(ClientLevel.class)
abstract class PuddleLevelMixin {
	@Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
	private void jaymospowers$melted(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
		PuddlesClient.serverSet((ClientLevel) (Object) this, pos, state);
	}

	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("RETURN"))
	private void jaymospowers$puddleChanged(BlockPos pos, BlockState state, int flags, int limit, CallbackInfoReturnable<Boolean> cir) {
		PuddlesClient.changed((ClientLevel) (Object) this, pos);
	}
}
