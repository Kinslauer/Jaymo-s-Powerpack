package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.blasts.BlastThrow;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A blast throws some of the blocks it breaks as real blocks that land where they come down ({@link BlastThrow}): each
 * block it breaks is broken as ever, but one picked to fly drops nothing and is thrown whole instead. Wrapping each
 * block's own breaking leaves the list of what breaks alone, so everything else that reads it (mending, wards, trees,
 * collapse) sees the same blast.
 */
@Mixin(ServerExplosion.class)
abstract class BlastThrowMixin {
	@Unique
	private BlastThrow.@Nullable Throw jaymoskingdoms$throw;

	@Inject(method = "interactWithBlocks", at = @At("HEAD"))
	private void jaymoskingdoms$plan(List<BlockPos> blown, CallbackInfo ci) {
		this.jaymoskingdoms$throw = BlastThrow.plan((ServerExplosion) (Object) this, blown);
	}

	@WrapOperation(method = "interactWithBlocks", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/state/BlockState;onExplosionHit(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Explosion;Ljava/util/function/BiConsumer;)V"))
	private void jaymoskingdoms$throwSome(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion,
		BiConsumer<ItemStack, BlockPos> drops, Operation<Void> original) {
		BlastThrow.Throw plan = this.jaymoskingdoms$throw;
		if (plan == null || !plan.picks(level, pos, state)) {
			original.call(state, level, pos, explosion, drops);
			return;
		}
		// broken as ever (its own breaking: neighbours told, a bed or a pot's doings) but nothing dropped, then thrown whole
		original.call(state, level, pos, explosion, (BiConsumer<ItemStack, BlockPos>) (stack, at) -> {
		});
		plan.thrown(level, pos, state);
	}
}
