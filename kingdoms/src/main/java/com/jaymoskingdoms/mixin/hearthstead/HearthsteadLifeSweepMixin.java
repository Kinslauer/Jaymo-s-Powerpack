package com.jaymoskingdoms.mixin.hearthstead;

import com.jaymoskingdoms.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hearthstead sweeps a village's blocks once (the tavern, stage, school, market, rails and water round its bell) and
 * marks it swept before it starts. With {@link HearthsteadMadeChunksMixin} a chunk still being made reads as not there,
 * so a sweep run then would miss what stands in it till the server restarts. The sweep waits instead while any chunk it
 * covers is on its way; the routines that ask for it ask again later.
 */
@Pseudo
@Mixin(targets = "com.hearthstead.life.VillageLife", remap = false)
abstract class HearthsteadLifeSweepMixin {
	/** How far round the bell VillageLife.scan sweeps. */
	@Unique
	private static final int REACH = 40;

	@Inject(method = "scan(Lnet/minecraft/server/level/ServerLevel;Lcom/hearthstead/life/VillageLife$Village;)V", at = @At("HEAD"),
		cancellable = true, require = 0)
	private static void jaymoskingdoms$sweepWhenMade(ServerLevel level, @Coerce Object village, CallbackInfo ci) {
		BlockPos bell = ((HearthsteadVillageAccess) village).jaymoskingdoms$bell();
		if (Loaded.beingMade(level, bell.getX() - REACH, bell.getZ() - REACH, bell.getX() + REACH, bell.getZ() + REACH)) {
			ci.cancel();
		}
	}
}
