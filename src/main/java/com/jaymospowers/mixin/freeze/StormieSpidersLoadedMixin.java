package com.jaymospowers.mixin.freeze;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Stormie Spiders (Halfstorm, LGPL 2.1, shipped unchanged, nothing of it copied) asks {@code Level.isLoaded} before its
 * spiders read a block on their way. In 26.3 that is also true of a chunk only scheduled, so a spider walking at the edge
 * of the loaded land held the server thread until the chunk ahead was made (11 s of stops in one crew run). Only land
 * that is made and loaded counts now; the spider passes over the rest, as the mod has it do for land that isn't loaded.
 * Skipped when Stormie Spiders isn't there.
 */
@Pseudo
@Mixin(targets = "win.demistorm.stormiespiders.common.entity.movement.AdvancedClimberPathNavigator", remap = false)
abstract class StormieSpidersLoadedMixin {
	@WrapOperation(method = {"getExactPathingTarget", "isSafeToStandAt", "isPositionClear"}, require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isLoaded(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean jaymospowers$madeAndLoaded(Level level, BlockPos pos, Operation<Boolean> original) {
		return original.call(level, pos) && Loaded.made(level, pos);
	}
}
