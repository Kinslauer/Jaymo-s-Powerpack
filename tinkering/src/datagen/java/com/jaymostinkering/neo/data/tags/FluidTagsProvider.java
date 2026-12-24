package com.jaymostinkering.neo.data.tags;

import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/** Tag provider for this registry with the constructor NeoForge gives Minecraft's own provider */
public abstract class FluidTagsProvider extends IntrinsicHolderTagsProvider<Fluid> {
  public FluidTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, String modId, @Nullable ExistingFileHelper existingFileHelper) {
    super(output, Registries.FLUID, lookupProvider, fluid -> fluid.builtInRegistryHolder().key(), modId, existingFileHelper);
  }
}
