package com.jaymospowers.mixin;

import com.jaymospowers.core.Solar;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Drowned come up out of the sea more on a high tide at night, most at a king tide ({@code docs/Solar-Day-Plan.md} T4):
 * the odds of a natural drowned spawn (one in 15 in their rivers and seas, one in 40 elsewhere) shortened by
 * {@link Solar#drownedTide}.
 */
@Mixin(Drowned.class)
abstract class DrownedTideMixin {
	@ModifyArg(method = "checkDrownedSpawnRules", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"))
	private static int jaymospowers$tide(int bound, @Local(argsOnly = true) ServerLevelAccessor level,
		@Local(argsOnly = true) EntitySpawnReason reason) {
		if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) {
			return bound;
		}
		return Math.max(1, Math.round(bound / Solar.drownedTide(level.getLevel())));
	}
}
