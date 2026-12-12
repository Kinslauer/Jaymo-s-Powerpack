package com.jaymospowers.mixin.freeze;

import com.jaymospowers.compat.Stacked;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Flowing Fluids (Traben, shipped unchanged, nothing of it copied) takes its sea level from the level, and a stacked
 * One Dimension level gives the top band's (high up in the sky), not the Overworld's. So it never drained the thin
 * water that creeps out over the sea one block above its top, and its random ticks kept refilling that sheet: thousands
 * of part-full blocks spreading sideways, while its water ticks took about a tenth of the server's tick when sailing
 * (spark, 2026-12-11). It now gets the Overworld band's own sea level ({@link Stacked#seaLevel}), so the sheet drains
 * as it does in an ordinary world.
 * <p>
 * Only its fallback is replaced: a sea level set in its own config (for every dimension, or for one) still wins. Other
 * levels, ordinary worlds and the client keep their own value. Skipped when Flowing Fluids isn't there.
 */
@Pseudo
@Mixin(targets = "traben.flowing_fluids.FFFluidUtils", remap = false)
abstract class FlowingFluidsSeaLevelMixin {
	@Inject(method = "seaLevel(Lnet/minecraft/world/level/LevelReader;)I", at = @At("RETURN"), cancellable = true,
		require = 0)
	private static void jaymospowers$overworldSea(LevelReader level, CallbackInfoReturnable<Integer> cir) {
		if (level instanceof ServerLevel server) {
			int given = cir.getReturnValueI();
			if (given == server.getSeaLevel()) {
				int sea = Stacked.seaLevel(server);
				if (sea != given) {
					cir.setReturnValue(sea);
				}
			}
		}
	}
}
