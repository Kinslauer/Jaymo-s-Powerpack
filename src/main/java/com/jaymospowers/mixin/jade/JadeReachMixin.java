package com.jaymospowers.mixin.jade;

import com.jaymospowers.core.LockOn;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Jade's server answers a panel's request for what an entity is doing (Kingdoms' task line, and the like) only within the
 * player's reach ({@code Jade.isOutOfReach}). Andy (2026-12-04) wants the panel on whoever you've hailed
 * ({@code client.compat.JadeOnHails}), and a hail holds from as far as {@link LockOn#RANGE}: so the one your lock holds is
 * never out of reach. Jade is "Jade" by Snownee, shipped unmodified; without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "snownee.jade.Jade", remap = false)
abstract class JadeReachMixin {
	@Inject(method = "isOutOfReach(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;D)Z", at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$lockedInReach(ServerPlayer player, BlockPos pos, double reach, CallbackInfoReturnable<Boolean> cir) {
		LivingEntity held = LockOn.focus(player);
		if (held != null && held.blockPosition().equals(pos)) {
			cir.setReturnValue(false);
		}
	}
}
