package com.jaymoskingdoms.mixin.countryroads;

import com.jaymoskingdoms.RoadPebbles;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-12-03): "The buttons placed on the ground naturally, should be able to be picked up as rocks". Country Roads
 * scatters stone buttons laid flat along its roads as pebbles ({@code Palette.pebble}); here each is one or two of Jaymo's
 * Powers' loose stone rocks instead, which a punch or right click picks up and a player can throw. Without Jaymo's Powers
 * the button stays.
 */
@Mixin(targets = "io.github.profetgit.countryroads.paint.Palette", remap = false)
abstract class PebbleRocksMixin {
	@Inject(method = "pebble", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$looseRock(int seed, CallbackInfoReturnable<BlockState> cir) {
		BlockState rock = RoadPebbles.rock(seed);
		if (rock != null) {
			cir.setReturnValue(rock);
		}
	}
}
