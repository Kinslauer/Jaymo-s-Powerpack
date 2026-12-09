package com.jaymospowers.test.nanite.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test-only: the game's own sounds (digging, blocks breaking, hits), logged the same way as the mod's
 * ("[nanotech-vsound] sound-file gametime volume pitch distance reach"), so a video can have them too.
 * The mod's own sounds are left to {@link SoundLogMixin}.
 */
@Mixin(SoundManager.class)
public abstract class VanillaSoundLogMixin {
	@Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;", at = @At("HEAD"))
	private void nanotechTest$logVanillaSound(final SoundInstance instance, final CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		if ("jaymosnanites".equals(instance.getIdentifier().getNamespace())) {
			return;
		}
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || instance.getOrResolve((SoundManager) (Object) this) == null) {
			return;
		}
		final Sound sound = instance.getSound();
		if (sound == null || sound == SoundManager.EMPTY_SOUND || sound == SoundManager.INTENTIONALLY_EMPTY_SOUND) {
			return;
		}
		final float volume = instance.getVolume();
		final boolean everywhere = instance.isRelative() || instance.getAttenuation() == SoundInstance.Attenuation.NONE;
		final double distance = everywhere ? 0.0
			: Math.sqrt(minecraft.gameRenderer.mainCamera().position().distanceToSqr(instance.getX(), instance.getY(), instance.getZ()));
		System.out.printf("[nanotech-vsound] %s %d %.3f %.3f %.2f %.1f%n", sound.getPath().getPath(), minecraft.level.getGameTime(), volume,
			instance.getPitch(), distance, everywhere ? 0.0F : sound.getAttenuationDistance(volume));
	}
}
