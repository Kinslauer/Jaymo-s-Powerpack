package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.disasters.Storms;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fronts only ({@link Storms#frontsOnly}, Andy's pick on the four-mods page, 2026-12-24): snow settles and cauldrons fill only
 * under a cell, where the precipitation tick asks the world's weather flag. Optional ({@code require = 0}): where the game's
 * precipitation tick asks where it rains instead ({@code precipitationAt}, which {@link LevelWeatherMixin} already makes the
 * cells'), there is nothing to change. Vanilla's own thunder needs nothing either: it strikes only where it rains, which with
 * fronts only is under a cell.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelFrontsMixin {
	@WrapOperation(method = "tickPrecipitation", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
	private boolean jaymoskingdoms$snowUnderCells(ServerLevel level, Operation<Boolean> original, BlockPos pos) {
		if (!Storms.frontsOnly(level)) {
			return original.call(level);
		}
		return Storms.cover(level, pos.getX() + 0.5, pos.getZ() + 0.5) > Storms.RAINS;
	}
}
