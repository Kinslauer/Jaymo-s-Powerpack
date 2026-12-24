package com.jaymostinkering.neo.common.data;

import com.jaymostinkering.neo.data.tags.IntrinsicHolderTagsProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/** Block tag provider, as NeoForge's */
public abstract class BlockTagsProvider extends IntrinsicHolderTagsProvider<Block> {
  @SuppressWarnings("deprecation")
  public BlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, Registries.BLOCK, lookupProvider, block -> block.builtInRegistryHolder().key(), modId, existingFileHelper);
  }
}
