package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.power.nanite.seed.SeedMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Seeded sand, gravel and the like keep their nanites as they fall and where they land (see SeedMoves). */
@Mixin(FallingBlockEntity.class)
public abstract class FallingSeedMixin {
	@Inject(method = "fall", at = @At("RETURN"))
	private static void nanotech$fell(final Level level, final BlockPos pos, final BlockState state, final CallbackInfoReturnable<FallingBlockEntity> cir) {
		if (level instanceof ServerLevel server && cir.getReturnValue() != null) {
			SeedMoves.fell(server, pos, cir.getReturnValue());
		}
	}

	@WrapOperation(
		method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z")
	)
	private boolean nanotech$landed(final Level level, final BlockPos pos, final BlockState state, final Operation<Boolean> original) {
		final boolean placed = original.call(level, pos, state);
		if (placed && level instanceof ServerLevel server) {
			SeedMoves.landed(server, pos, (FallingBlockEntity) (Object) this);
		}
		return placed;
	}

	@WrapOperation(
		method = "tick",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/FallingBlockEntity;spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;")
	)
	private ItemEntity nanotech$broke(final FallingBlockEntity self, final ServerLevel level, final ItemLike item, final Operation<ItemEntity> original) {
		final ItemEntity dropped = original.call(self, level, item);
		SeedMoves.broke(level, self);
		return dropped;
	}
}
