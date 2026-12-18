package com.jaymoskingdoms.mixin;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy's clip, 2026-12-17: woken in a dark oak wood, "an obscene amount of items on the ground" (saplings, sticks and
 * apples: what leaves drop as they decay), though every tree still stood. His map showed why: whole chunks of new land
 * came in with their leaves marked "far from any wood" (the game's default, distance 7), standing beside their trunks,
 * and only got their true distance once the land started ticking. Each one whose decay tick came first fell.
 * <p>
 * Now a leaf about to decay looks for itself first: through the leaves, as the game counts it, out to six blocks, for a
 * log or anything else that keeps leaves on. Found, it takes its true distance (its neighbours learn theirs from it the
 * usual way) and stays; only a leaf with truly no wood near falls. A leaf whose search runs into land that isn't loaded
 * stays for now.
 */
@Mixin(LeavesBlock.class)
abstract class LeafDecayCheckMixin {
	@Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$onlyIfNoWood(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		if (state.getValue(LeavesBlock.PERSISTENT) || state.getValue(LeavesBlock.DISTANCE) < LeavesBlock.DECAY_DISTANCE) {
			return;
		}
		int found = jaymoskingdoms$woodWithin(level, pos);
		if (found < LeavesBlock.DECAY_DISTANCE) {
			ci.cancel();
			if (found > 0) {
				level.setBlock(pos, state.setValue(LeavesBlock.DISTANCE, found), Block.UPDATE_ALL);
			}
		}
	}

	/**
	 * How far (through leaves) the nearest wood is from {@code from}, at most 6; {@link LeavesBlock#DECAY_DISTANCE} if
	 * there's none, 0 if the search reached land that isn't loaded (keep the leaf).
	 */
	private static int jaymoskingdoms$woodWithin(ServerLevel level, BlockPos from) {
		Long2IntOpenHashMap seen = new Long2IntOpenHashMap();
		Deque<BlockPos> open = new ArrayDeque<>();
		seen.put(from.asLong(), 0);
		open.add(from);
		while (!open.isEmpty()) {
			BlockPos at = open.poll();
			int d = seen.get(at.asLong());
			if (d >= LeavesBlock.DECAY_DISTANCE - 1) {
				continue;
			}
			for (Direction dir : Direction.values()) {
				BlockPos n = at.relative(dir);
				if (seen.containsKey(n.asLong())) {
					continue;
				}
				if (level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(n.getX()), SectionPos.blockToSectionCoord(n.getZ())) == null) {
					return 0;
				}
				BlockState s = level.getBlockState(n);
				if (s.is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY)) {
					return d + 1;
				}
				seen.put(n.asLong(), d + 1);
				if (s.getBlock() instanceof LeavesBlock) {
					open.add(n);
				}
			}
		}
		return LeavesBlock.DECAY_DISTANCE;
	}
}
