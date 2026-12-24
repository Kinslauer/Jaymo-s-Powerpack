package slimeknights.mantle.registration.deferred;

import com.jaymostinkering.neo.registries.DeferredHolder;
import com.jaymostinkering.neo.registries.DeferredRegister;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** {@link DeferredRegister} for loot condition codecs, providing a non-supplier register method. */
public class LootConditionDeferredRegister extends DeferredRegister<MapCodec<? extends LootItemCondition>> {
  public LootConditionDeferredRegister(String namespace) {
    super(Registries.LOOT_CONDITION_TYPE, namespace);
  }

  /** Registers a loot condition from the given codec */
  public <T extends LootItemCondition> DeferredHolder<MapCodec<? extends LootItemCondition>, MapCodec<T>> register(String name, MapCodec<T> codec) {
    return register(name, () -> codec);
  }
}
