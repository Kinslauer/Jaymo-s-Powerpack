package com.jaymoskingdoms.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.OptionalInt;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A tree the game grows leaves the ground with every leaf knowing how far it is from the wood. Quick Leaf Decay (CC0,
 * shipped unchanged, nothing of it copied) only lets a leaf count another of its own kind, and works out which kind that
 * is while one leaf is being updated. When a whole tree is measured no leaf is being updated, so it said no leaf counts:
 * every leaf of every tree the game grew stayed at the farthest distance. Each then had to find its own by ticking once
 * its land loaded, 9 to 14% of the server's time on test flights, and some fell first (see {@link LeafDecayCheckMixin}).
 * Here, for a tree being grown, the question is answered as the game answers it.
 */
@Mixin(TreeFeature.class)
abstract class TreeLeafDistanceMixin {
	@WrapOperation(method = "updateLeaves", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/LeavesBlock;getOptionalDistanceAt(Lnet/minecraft/world/level/block/state/BlockState;)Ljava/util/OptionalInt;"))
	private static OptionalInt jaymoskingdoms$asTheGameDoes(BlockState state, Operation<OptionalInt> original) {
		if (state.is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY)) {
			return OptionalInt.of(0);
		}
		return state.hasProperty(LeavesBlock.DISTANCE) ? OptionalInt.of(state.getValue(LeavesBlock.DISTANCE)) : OptionalInt.empty();
	}
}
