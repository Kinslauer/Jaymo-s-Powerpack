package com.jaymoskingdoms.gritshell;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * A round mud pan on dry swamp ground with a gritshell asleep in it (the mod's mud_patch): the dirt dug out to mud one or
 * two deep, a ragged rim with some coarse dirt, and the beast buried hidden in the middle ({@link Gritshell#hide}). It's
 * placed once, when the chunk is made, so a pit whose gritshell died stays empty (Andy's pick: no respawn).
 */
public record MudPit() implements Feature {
	public static final MapCodec<MudPit> CODEC = MapCodec.unit(new MudPit());
	static final int RADIUS = 4;
	static final float RIM_KEPT = 0.45F, RIM_COARSE = 0.2F;

	@Override
	public MapCodec<MudPit> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin);
		if (!level.getFluidState(top).isEmpty() || !level.getFluidState(top.below()).isEmpty()) {
			return false;
		}
		BlockPos center = top.below();
		if (!level.getBlockState(center).is(BlockTags.DIRT)) {
			return false;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int inner = (RADIUS - 1) * (RADIUS - 1);
		for (int x = -RADIUS; x <= RADIUS; x++) {
			for (int z = -RADIUS; z <= RADIUS; z++) {
				int d = x * x + z * z;
				if (d > RADIUS * RADIUS || d > inner && random.nextFloat() >= RIM_KEPT) {
					continue;
				}
				at.set(center.getX() + x, center.getY(), center.getZ() + z);
				int surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at).getY() - 1;
				int depth = d > inner ? 1 : random.nextInt(2) + 1;
				for (int y = surface; y > surface - depth; y--) {
					at.setY(y);
					if (level.getBlockState(at).is(BlockTags.DIRT)) {
						BlockState mud = y == surface && d > inner && random.nextFloat() < RIM_COARSE ? Blocks.COARSE_DIRT.defaultBlockState()
							: Blocks.MUD.defaultBlockState();
						level.setBlock(at, mud, 2);
					}
				}
			}
		}
		Gritshell gritshell = Gritshells.GRITSHELL.create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
		if (gritshell != null) {
			BlockPos stand = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center);
			gritshell.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			gritshell.hide();
			gritshell.finalizeSpawn(level, level.getCurrentDifficultyAt(stand), EntitySpawnReason.CHUNK_GENERATION, null);
			level.addFreshEntityWithPassengers(gritshell);
		}
		return true;
	}
}
