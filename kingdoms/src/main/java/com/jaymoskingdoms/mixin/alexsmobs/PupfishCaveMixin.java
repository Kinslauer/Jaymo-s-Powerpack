package com.jaymoskingdoms.mixin.alexsmobs;

import com.jaymoskingdoms.wild.PupfishHole;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The pupfish spawns only in water under a roof below the sea. A stacked level's sea level is the top band's, so in a
 * One Dimension world this reads the Overworld band's sea instead ({@link PupfishHole#inCave}). Skipped without Alex's Mobs.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityDevilsHolePupfish", remap = false)
abstract class PupfishCaveMixin {
	@Inject(method = "isInCave", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$overworldSea(ServerLevelAccessor level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		Boolean cave = PupfishHole.inCave(level, pos);
		if (cave != null) {
			cir.setReturnValue(cave);
		}
	}
}
