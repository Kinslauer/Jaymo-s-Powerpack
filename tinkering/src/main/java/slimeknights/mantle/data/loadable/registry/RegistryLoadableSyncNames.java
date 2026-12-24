package slimeknights.mantle.data.loadable.registry;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

/**
 * Same as {@link RegistryLoadable} but syncs on the packet buffer using resource locations instead of integer IDs.
 * @see RegistryHolderLoadable
 * @see LazyRegistryLoadable
 */
@SuppressWarnings("unused")  // API
public record RegistryLoadableSyncNames<T>(Registry<T> registry, Identifier registryId) implements BaseRegistryLoadable.SyncNames<T> {
  public RegistryLoadableSyncNames(Registry<T> registry) {
    this(registry, registry.key().identifier());
  }
}
