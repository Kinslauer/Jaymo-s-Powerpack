package com.jaymostinkering.neo.common.util;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.Tag;

/** Stands in for NeoForge's INBTSerializable: something that saves to and loads from a tag */
public interface INBTSerializable<T extends Tag> {
  T serializeNBT(HolderLookup.Provider provider);

  void deserializeNBT(HolderLookup.Provider provider, T nbt);
}
