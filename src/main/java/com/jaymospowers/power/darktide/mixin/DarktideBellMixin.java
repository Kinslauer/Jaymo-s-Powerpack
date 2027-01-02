package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideBells;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Each stroke of a bell, whoever rings it, carries through the Maelstrom's water it hangs in ({@link DarktideBells}). */
@Mixin(BellBlock.class)
abstract class DarktideBellMixin {
	@Inject(method = "attemptToRing(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("RETURN"))
	private void jaymospowers$stroke(Entity by, Level level, BlockPos pos, Direction from, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && level instanceof ServerLevel server) {
			DarktideBells.rung(server, Vec3.atCenterOf(pos));
		}
	}
}
