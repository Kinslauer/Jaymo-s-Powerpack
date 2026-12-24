package com.jaymoskingdoms.mixin.machinery;

import com.jaymoskingdoms.MachineryCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Immersive Machinery's tunnel digger bores its blocks out in its {@code Utils.mineBlock}: just before each goes,
 * Powers' cave-ins have their chance at the roof over it, as under a pick ({@link MachineryCompat#caveIn}).
 */
@Mixin(targets = "immersive_machinery.Utils")
abstract class TunnelCaveInMixin {
	@Inject(method = "mineBlock", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerLevel;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"))
	private static void jaymoskingdoms$caveIn(ServerLevel level, BlockPos pos, @Coerce Entity machine, CallbackInfoReturnable<Float> cir) {
		MachineryCompat.caveIn(level, pos);
	}
}
