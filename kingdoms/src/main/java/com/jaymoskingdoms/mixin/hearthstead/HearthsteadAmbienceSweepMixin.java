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
 * Hearthstead's ambience sweeps a village's blocks once (ovens, flowers, lily pads, the well, the campfire) the first time
 * it looks at it, from the village's look or a child's play. As in {@link HearthsteadLifeSweepMixin}, both wait while any
 * chunk the sweep covers is still being made, rather than miss what stands there till a restart. The whole look waits,
 * not only the sweep: each uses what the sweep finds straight after.
 */
@Pseudo
@Mixin(targets = "com.hearthstead.life.Ambience", remap = false)
abstract class HearthsteadAmbienceSweepMixin {
	/** How far round the bell Ambience.scan sweeps. */
	@Unique
	private static final int REACH = 48;

	@Inject(method = "village(Lnet/minecraft/server/level/ServerLevel;Lcom/hearthstead/life/VillageLife$Village;J)V", at = @At("HEAD"),
		cancellable = true, require = 0)
	private static void jaymoskingdoms$sweepWhenMade(ServerLevel level, @Coerce Object village, long time, CallbackInfo ci) {
		if (jaymoskingdoms$waits(level, village)) {
			ci.cancel();
		}
	}

	@Inject(method = "play(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/villager/Villager;Lcom/hearthstead/life/VillageLife$Village;J)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$playWhenMade(ServerLevel level, @Coerce Object child, @Coerce Object village, long time, CallbackInfo ci) {
		if (jaymoskingdoms$waits(level, village)) {
			ci.cancel();
		}
	}

	/** The village hasn't been swept yet and land round its bell is still being made. */
	@Unique
	private static boolean jaymoskingdoms$waits(ServerLevel level, Object village) {
		HearthsteadVillageAccess v = (HearthsteadVillageAccess) village;
		BlockPos bell = v.jaymoskingdoms$bell();
		return v.jaymoskingdoms$ovens() == null
			&& Loaded.beingMade(level, bell.getX() - REACH, bell.getZ() - REACH, bell.getX() + REACH, bell.getZ() + REACH);
	}
}
