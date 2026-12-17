package com.jaymoskingdoms.mixin.alexsmobs;

import com.jaymoskingdoms.wild.DevilsHole;
import com.jaymoskingdoms.wild.DevilsPalm;
import com.jaymoskingdoms.wild.PupfishHole;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Where a Devil's Hole is known, the pupfish spawns only in its pool's water, while the pool is well
 * ({@link DevilsHole#lets}): the pool is open to the sky and stands above the sea, so Alex's "cave" test is set aside there.
 * <p>
 * Otherwise the pupfish spawns only in water under a roof below the sea. A stacked level's sea level is the top band's, so in a
 * One Dimension world this reads the Overworld band's sea instead ({@link PupfishHole#inCave}). Skipped without Alex's Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityDevilsHolePupfish", remap = false)
abstract class PupfishCaveMixin {
	@Inject(method = "isInCave", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$overworldSea(ServerLevelAccessor level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		// the Devil's Hole: the pool's open water stands for Alex's cave, while the pool is well (DevilsHole#lets)
		if (DevilsPalm.pool(level.getLevel()) != null) {
			cir.setReturnValue(DevilsHole.lets(level.getLevel(), pos));
			return;
		}
		Boolean cave = PupfishHole.inCave(level, pos);
		if (cave != null) {
			cir.setReturnValue(cave);
		}
	}
}
