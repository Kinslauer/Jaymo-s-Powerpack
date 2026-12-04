package com.jaymospowers.client.mixin;

import com.jaymospowers.client.sound.SoundStall;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.audio.Library;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A stuck sound thread never freezes the game (see SoundStall). Vanilla asks the sound thread for a channel and waits for
 * it on the game's thread; here that wait is capped, and a sound that can't get one in time isn't played.
 */
@Mixin(SoundEngine.class)
abstract class SoundStallMixin {
	@WrapOperation(method = "play", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/sounds/ChannelAccess;createHandle(Lcom/mojang/blaze3d/audio/Library$Pool;)Ljava/util/concurrent/CompletableFuture;"))
	private CompletableFuture<ChannelAccess.ChannelHandle> jaymospowers$noStall(ChannelAccess access, Library.Pool pool,
			Operation<CompletableFuture<ChannelAccess.ChannelHandle>> original) {
		return SoundStall.handle(() -> original.call(access, pool));
	}
}
