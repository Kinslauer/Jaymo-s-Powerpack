package com.jaymoskingdoms.mixin.signpost;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gollorum.signpost.minecraft.block.tiles.PostTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Signpost (Gollorum, GPL-3.0-only; shipped unchanged) tidies each village signpost a moment after it appears, and every
 * part it takes off marks the post changed. Marking a block entity changed also pokes the blocks beside it for
 * comparators, and a post at the edge of the land being made sent that poke into a chunk still being made: the whole
 * server waited for it, 1.3 to 3.1 s at a time, as a new world made its land ahead (2026-12-18). Andy's pick: while
 * any chunk within reach of that poke isn't loaded, the post is only marked to be saved with its chunk. A signpost gives
 * comparators nothing to read, so nothing is lost.
 */
@Mixin(value = PostTile.class, remap = false)
abstract class PostChangedLoadedMixin {
	/** How far from the post the comparator poke reads (blocks): a neighbour, and the block beyond a solid one. */
	@Unique
	private static final int POKE_REACH = 2;

	@WrapOperation(method = {"removePart", "notifyMutation"}, require = 0,
		at = @At(value = "INVOKE", target = "Lgollorum/signpost/minecraft/block/tiles/PostTile;setChanged()V"))
	private void jaymoskingdoms$onlyIntoLoadedLand(PostTile post, Operation<Void> original) {
		Level level = post.getLevel();
		if (level != null && !level.isClientSide()) {
			BlockPos pos = post.getBlockPos();
			int x0 = SectionPos.blockToSectionCoord(pos.getX() - POKE_REACH), x1 = SectionPos.blockToSectionCoord(pos.getX() + POKE_REACH);
			int z0 = SectionPos.blockToSectionCoord(pos.getZ() - POKE_REACH), z1 = SectionPos.blockToSectionCoord(pos.getZ() + POKE_REACH);
			for (int cx = x0; cx <= x1; cx++) {
				for (int cz = z0; cz <= z1; cz++) {
					if (level.getChunkSource().getChunkNow(cx, cz) == null) {
						level.blockEntityChanged(pos);
						return;
					}
				}
			}
		}
		original.call(post);
	}
}
