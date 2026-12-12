package com.jaymospowers.mixin.fishofthieves;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fish of Thieves (SteveKunG and others, MIT; shipped unchanged, nothing of it copied) gives each of its fish a sensor
 * that looks for the nearest magma block or down-dragging bubble column within 10 blocks. It reads every one of the
 * ~9,000 blocks around the fish one by one (Level.getBlockState and a tag test each): about 2% of the Deck's tick in
 * the 2026-12 spark profile. The same search now goes through the game's block-state filter, which skips each chunk
 * section whose palette can't hold such a block, so open water costs almost nothing. Same positions in the same order,
 * same test, so the same block is found. Skipped when Fish of Thieves isn't there.
 */
@Pseudo
@Mixin(targets = "com.stevekung.fishofthieves.entity.ai.sensing.MagmaBlockSensor", remap = false)
abstract class MagmaSensorScanMixin {
	/** Its {@code fishofthieves:fish_repellents} block tag (magma blocks and bubble columns). */
	private static final TagKey<Block> FISH_REPELLENTS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("fishofthieves", "fish_repellents"));
	/** Its own repellent test: in the tag, and a bubble column only when it drags down. */
	private static final Predicate<BlockState> REPELLENT = state -> state.is(FISH_REPELLENTS)
		&& (!state.is(Blocks.BUBBLE_COLUMN) || state.getValue(BubbleColumnBlock.DRAG_DOWN));

	@Inject(method = "findNearestRepellent(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)Ljava/util/Optional;",
			at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$sectionSkippingScan(ServerLevel level, LivingEntity entity, CallbackInfoReturnable<Optional<BlockPos>> cir) {
		cir.setReturnValue(level.findBlocksInBoxByManhattanDistance(entity.blockPosition(), 10, 10).filterState(REPELLENT).findFirst());
	}
}
