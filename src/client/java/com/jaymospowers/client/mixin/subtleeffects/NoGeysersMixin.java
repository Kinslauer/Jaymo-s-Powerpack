package com.jaymospowers.client.mixin.subtleeffects;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Subtle Effects' geysers (flame and smoke from netherrack, blackstone and soul soil; bubbles from sand, gravel, dirt
 * and clay under water) are off, by Andy's pick (2026-12-19). Its geyser check ran on every block the game's random
 * display tick visits around the player, and read its block lists through Fzzy Config each time: 1.7 s of a 200 s spark
 * profile (Z6TOyWNoRh) on the main thread, for a rare effect. Fireflies and biome dust are kept. Subtle Effects
 * (all rights reserved, MincraftEinstein) is shipped unchanged; nothing of it is copied, and without it this does nothing.
 */
@Pseudo
@Mixin(targets = "einstein.subtle_effects.ticking.GeyserManager", remap = false)
abstract class NoGeysersMixin {
	@Inject(method = "tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$noGeysers(Level level, BlockState state, BlockPos pos, CallbackInfo ci) {
		ci.cancel();
	}
}
