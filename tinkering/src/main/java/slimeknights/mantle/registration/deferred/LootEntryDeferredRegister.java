package slimeknights.mantle.registration.deferred;

import com.jaymostinkering.neo.registries.DeferredHolder;
import com.jaymostinkering.neo.registries.DeferredRegister;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;

/** {@link DeferredRegister} for loot pool entry codecs, providing a non-supplier register method. */
public class LootEntryDeferredRegister extends DeferredRegister<MapCodec<? extends LootPoolEntryContainer>> {
  public LootEntryDeferredRegister(String namespace) {
    super(Registries.LOOT_POOL_ENTRY_TYPE, namespace);
  }

  /** Registers a loot entry from the given codec */
  public <T extends LootPoolEntryContainer> DeferredHolder<MapCodec<? extends LootPoolEntryContainer>, MapCodec<T>> register(String name, MapCodec<T> codec) {
    return register(name, () -> codec);
  }
}
