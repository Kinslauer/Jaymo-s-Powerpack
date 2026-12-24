package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.GolemOrders;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.state.pattern.BlockPattern;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A golem put together out of blocks knows who made it ({@link GolemOrders#built}). */
@Mixin(CarvedPumpkinBlock.class)
abstract class GolemBuiltMixin {
	@Inject(method = "spawnGolemInWorld", at = @At("HEAD"))
	private static void jaymoskingdoms$maker(Level level, BlockPattern.BlockPatternMatch match, Entity golem, BlockPos at, CallbackInfo ci) {
		GolemOrders.built(level, golem, at);
	}
}
