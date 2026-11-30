package com.jaymoskingdoms.monsters.corpse;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/**
 * Old bones lying in the caves ({@link OldBonesBlock}): the placed feature (worldgen/placed_feature/old_bones) gives a cave
 * height, and this finds the cave floor under it, out of the sky, and lays one down: mostly a slumped skeleton, now and then a
 * kneeling fallen warrior ({@link #WARRIOR_SHARE}), each with its blade at {@link #bladeChance}.
 */
public record OldBonesFeature(float bladeChance) implements Feature {
	public static final MapCodec<OldBonesFeature> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
		Codec.FLOAT.fieldOf("blade_chance").forGetter(OldBonesFeature::bladeChance)).apply(i, OldBonesFeature::new));
	/** How far down a floor is looked for; the share that are fallen warriors. */
	static final int REACH = 16;
	static final float WARRIOR_SHARE = 0.3F;

	@Override
	public MapCodec<OldBonesFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		BlockPos.MutableBlockPos p = origin.mutable();
		for (int i = 0; i < REACH; i++, p.move(Direction.DOWN)) {
			BlockState here = level.getBlockState(p);
			if (!here.isAir() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
				continue;
			}
			if (level.canSeeSky(p) || !level.getBlockState(p.above()).isAir()) {
				return false;
			}
			Block bones = random.nextFloat() < WARRIOR_SHARE ? CorpseEaters.FALLEN_WARRIOR : CorpseEaters.OLD_SKELETON;
			level.setBlock(p, OldBonesBlock.lying(bones, random, this.bladeChance), Block.UPDATE_CLIENTS);
			return true;
		}
		return false;
	}
}
