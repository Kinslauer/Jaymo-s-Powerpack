package com.jaymospowers.test.nanite.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Test-only: the test game runs without audio, so this writes each of the mod's sounds to the log
 * (when it plays, how loud, its pitch, and how far it is from the camera). The video script mixes
 * the real sound files in at those moments.
 */
@Mixin(ClientLevel.class)
public abstract class SoundLogMixin {
	@Inject(method = "playSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZJ)V", at = @At("HEAD"))
	private void nanotechTest$logSound(final double x, final double y, final double z, final SoundEvent sound, final SoundSource source,
		final float volume, final float pitch, final boolean distanceDelay, final long seed, final CallbackInfo ci) {
		if (!"jaymosnanites".equals(sound.location().getNamespace())) {
			return;
		}
		final ClientLevel level = (ClientLevel) (Object) this;
		final double distance = Math.sqrt(Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(x, y, z));
		System.out.printf("[nanotech-sound] %s %d %.3f %.3f %.2f%n", sound.location().getPath(), level.getGameTime(), volume, pitch, distance);
	}
}
