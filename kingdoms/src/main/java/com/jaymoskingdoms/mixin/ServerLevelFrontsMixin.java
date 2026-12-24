package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.disasters.Storms;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fronts only ({@link Storms#frontsOnly}, Andy's pick on the four-mods page, 2026-12-24): the server's own weather stops
 * falling everywhere at once. Vanilla's thunder no longer strikes at random all over the loaded land while its clock says
 * it thunders (only the cells' bolts fall, {@code Storms#strike}), and snow settles and cauldrons fill only under a cell.
 * Where it rains for everything else is {@code precipitationAt} ({@link LevelWeatherMixin}).
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelFrontsMixin {
	@WrapOperation(method = "tickChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
	private boolean jaymoskingdoms$noStrayThunder(ServerLevel level, Operation<Boolean> original) {
		return original.call(level) && !Storms.frontsOnly(level);
	}

	@WrapOperation(method = "tickPrecipitation", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRaining()Z"))
	private boolean jaymoskingdoms$snowUnderCells(ServerLevel level, Operation<Boolean> original, BlockPos pos) {
		if (!Storms.frontsOnly(level)) {
			return original.call(level);
		}
		return Storms.cover(level, pos.getX() + 0.5, pos.getZ() + 0.5) > Storms.RAINS;
	}
}
