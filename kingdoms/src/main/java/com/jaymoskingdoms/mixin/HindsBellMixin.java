package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.HindsMen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Each stroke of a bell somebody rings is heard by the {@link HindsMen Hind's men} near it. */
@Mixin(BellBlock.class)
abstract class HindsBellMixin {
	@Inject(method = "attemptToRing(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("RETURN"))
	private void jaymoskingdoms$stroke(Entity by, Level level, BlockPos pos, Direction from, CallbackInfoReturnable<Boolean> cir) {
		// (a town's own alarm is rung by nobody, and isn't for them)
		if (by != null && cir.getReturnValueZ() && level instanceof ServerLevel server) {
			HindsMen.rung(server, pos);
		}
	}
}
