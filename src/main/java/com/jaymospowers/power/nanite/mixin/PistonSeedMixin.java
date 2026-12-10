package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import com.jaymospowers.power.nanite.seed.SeedMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A piston moving seeded blocks takes their nanites along (see SeedMoves). */
@Mixin(PistonBaseBlock.class)
public abstract class PistonSeedMixin {
	@WrapOperation(
		method = "moveBlocks",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/piston/PistonStructureResolver;getToPush()Ljava/util/List;")
	)
	private List<BlockPos> nanotech$carry(final PistonStructureResolver resolver, final Operation<List<BlockPos>> original,
		@Local(argsOnly = true) final Level level, @Local(argsOnly = true) final Direction direction, @Local(argsOnly = true) final boolean extending) {
		final List<BlockPos> moving = original.call(resolver);
		if (level instanceof ServerLevel server) {
			SeedMoves.pushed(server, moving, extending ? direction : direction.getOpposite());
		}
		return moving;
	}
}
