package com.jaymoskingdoms.blossomland;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Places a randomly chosen natural structure template (fir/larch trees, bushes, mossy rocks, fallen logs) on Mohknee
 * with a random 90-degree rotation, centred horizontally on the origin.
 */
public record BlossomTemplateFeature(List<Identifier> templates, int yOffset, boolean requireSoil) implements Feature {
	public static final MapCodec<BlossomTemplateFeature> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
		Identifier.CODEC.listOf().fieldOf("templates").forGetter(BlossomTemplateFeature::templates),
		Codec.INT.optionalFieldOf("y_offset", 0).forGetter(BlossomTemplateFeature::yOffset),
		Codec.BOOL.optionalFieldOf("require_soil", true).forGetter(BlossomTemplateFeature::requireSoil)
	).apply(i, BlossomTemplateFeature::new));

	@Override
	public MapCodec<BlossomTemplateFeature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		if (this.templates.isEmpty()) {
			return false;
		}
		if (this.requireSoil) {
			BlockState below = level.getBlockState(origin.below());
			if (!below.is(BlockTags.DIRT) && !below.is(Blocks.SNOW_BLOCK) && !below.is(Blocks.MOSS_BLOCK) && !below.is(BlockTags.BASE_STONE_OVERWORLD)) {
				return false;
			}
		}
		if (!level.getFluidState(origin).isEmpty()) {
			return false;
		}
		Identifier id = this.templates.get(random.nextInt(this.templates.size()));
		Optional<StructureTemplate> opt = level.getLevel().getStructureTemplateManager().get(id);
		if (opt.isEmpty()) {
			return false;
		}
		StructureTemplate template = opt.get();
		Rotation rot = Rotation.getRandom(random);
		Vec3i size = template.getSize(rot);
		BlockPos corner = origin.offset(-size.getX() / 2, this.yOffset, -size.getZ() / 2);
		StructurePlaceSettings settings = new StructurePlaceSettings()
			.setRotation(rot)
			.setRandom(random)
			.addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
		return template.placeInWorld(level, corner, corner, settings, random, Block.UPDATE_CLIENTS);
	}
}
