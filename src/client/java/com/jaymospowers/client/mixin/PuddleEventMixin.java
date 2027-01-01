package com.jaymospowers.client.mixin;

import com.jaymospowers.client.wet.PuddlesClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelEventHandler;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A potion or a cauldron that breaks leaves what was in it on the ground (see {@link PuddlesClient#levelEvent}). */
@Mixin(LevelEventHandler.class)
abstract class PuddleEventMixin {
	@Shadow
	@Final
	private ClientLevel level;

	@Inject(method = "levelEvent", at = @At("HEAD"))
	private void jaymospowers$spill(int type, BlockPos pos, int data, CallbackInfo ci) {
		PuddlesClient.levelEvent(this.level, type, pos, data);
	}
}
