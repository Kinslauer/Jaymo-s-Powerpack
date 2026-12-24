package com.jaymostinkering.neo.data.tags;

import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/** Tag provider for this registry with the constructor NeoForge gives Minecraft's own provider */
public abstract class BiomeTagsProvider extends TagsProvider<Biome> {
  public BiomeTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, Registries.BIOME, lookupProvider, modId, existingFileHelper);
  }
}
