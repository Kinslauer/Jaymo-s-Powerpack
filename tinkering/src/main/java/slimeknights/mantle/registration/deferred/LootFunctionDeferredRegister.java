package slimeknights.mantle.registration.deferred;

import com.jaymostinkering.neo.registries.DeferredHolder;
import com.jaymostinkering.neo.registries.DeferredRegister;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

/** {@link DeferredRegister} for loot function codecs, providing a non-supplier register method. */
public class LootFunctionDeferredRegister extends DeferredRegister<MapCodec<? extends LootItemFunction>> {
  public LootFunctionDeferredRegister(String namespace) {
    super(Registries.LOOT_FUNCTION_TYPE, namespace);
  }

  /** Registers a loot function from the given codec */
  public <T extends LootItemFunction> DeferredHolder<MapCodec<? extends LootItemFunction>, MapCodec<T>> register(String name, MapCodec<T> codec) {
    return register(name, () -> codec);
  }
}
