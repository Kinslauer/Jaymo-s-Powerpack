package com.jaymoskingdoms.mixin;

import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The biomes a world's structure placement goes by, for the builds that stand in one spot of it ({@code Lone}). */
@Mixin(ChunkGeneratorStructureState.class)
public interface StructureStateAccessor {
	@Accessor("biomeSource")
	BiomeSource jaymoskingdoms$biomeSource();
}
