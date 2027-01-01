package com.jaymospowers.mixin;

import com.jaymospowers.core.topple.Topple;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's arrow or thrown blade that strikes something hanging, or the chain it hangs by, brings it down ({@link Topple}). */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class HungShotMixin {
	@Inject(method = "onProjectileHit", at = @At("TAIL"))
	private void jaymospowers$cutDown(Level level, BlockState state, BlockHitResult hit, Projectile projectile, CallbackInfo ci) {
		if (projectile instanceof AbstractArrow arrow && level instanceof ServerLevel server) {
			Topple.shot(server, hit.getBlockPos(), arrow);
		}
	}
}
