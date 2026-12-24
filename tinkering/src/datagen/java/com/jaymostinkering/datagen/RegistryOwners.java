package com.jaymostinkering.datagen;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import java.lang.reflect.Field;

/**
 * Makes holders and tag sets that name something by key alone, for data that refers to things this generator run
 * does not hold: a tag whose contents are written elsewhere, a structure from a later stage, a loot table written by
 * another provider. A holder is only written out if it belongs to the registry it is written for. The lookups a
 * provider gets are wrappers around that registry, so the owner is borrowed from an entry the registry already has.
 */
public final class RegistryOwners {
  private RegistryOwners() {}

  /** Gets the owner the entries of the given registry have */
  @SuppressWarnings("unchecked")
  public static <T> HolderOwner<T> owner(HolderLookup.Provider registries, ResourceKey<? extends Registry<T>> registry) {
    Holder.Reference<T> existing = registries.lookupOrThrow(registry).listElements().findFirst()
      .orElseThrow(() -> new IllegalStateException("Registry " + registry.identifier() + " has no entries to borrow an owner from"));
    try {
      Field field = Holder.Reference.class.getDeclaredField("owner");
      field.setAccessible(true);
      return (HolderOwner<T>) field.get(existing);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Cannot read the owner of " + existing, e);
    }
  }

  /** Makes a holder that only knows its key */
  public static <T> Holder<T> reference(HolderLookup.Provider registries, ResourceKey<T> key) {
    return Holder.Reference.createStandAlone(owner(registries, key.registryKey()), key);
  }

  /** Makes a tag set that only knows its name */
  public static <T> HolderSet.Named<T> tag(HolderLookup.Provider registries, TagKey<T> tag) {
    return HolderSet.emptyNamed(owner(registries, tag.registry()), tag);
  }
}
