package slimeknights.tconstruct.common.data;

import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import slimeknights.mantle.fluid.UnplaceableFluid;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.function.Function;

/**
 * Makes stand-in registry entries for other mods' things while data is generated, so recipes and effects can name
 * them. Registries are closed by the time the generators run, so each stand-in opens its registry for one entry.
 * Only the data generators may use this.
 */
public class FakeRegistryEntry {
  private static final Field FROZEN = field("frozen");
  private static final Field INTRUSIVE_HOLDERS = field("unregisteredIntrusiveHolders");

  private static Field field(String name) {
    try {
      Field field = MappedRegistry.class.getDeclaredField(name);
      field.setAccessible(true);
      return field;
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Minecraft's registry no longer has the field " + name, e);
    }
  }

  /** Registers a stand-in unless something has the ID already */
  @SuppressWarnings("unchecked")
  private static <T extends R, R> Holder.Reference<R> getOrCreate(Registry<R> registry, Identifier id, boolean intrusive, Function<ResourceKey<R>, T> constructor) {
    ResourceKey<R> key = ResourceKey.create((ResourceKey<? extends Registry<R>>) registry.key(), id);
    if (registry.containsKey(id)) {
      return registry.getOrThrow(key);
    }
    synchronized (FakeRegistryEntry.class) {
      if (registry.containsKey(id)) {
        return registry.getOrThrow(key);
      }
      try {
        FROZEN.setBoolean(registry, false);
        if (intrusive) {
          INTRUSIVE_HOLDERS.set(registry, new IdentityHashMap<>());
        }
        return (Holder.Reference<R>) (Holder.Reference<?>) Registry.registerForHolder(registry, key, constructor.apply(key));
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException("Couldn't open " + registry.key().identifier() + " for " + id, e);
      } finally {
        try {
          INTRUSIVE_HOLDERS.set(registry, null);
          FROZEN.setBoolean(registry, true);
        } catch (ReflectiveOperationException e) {
          throw new IllegalStateException(e);
        }
      }
    }
  }

  /** Gets or creates a fake block with the given ID */
  public static Block block(Identifier id) {
    return getOrCreate(BuiltInRegistries.BLOCK, id, true, key -> new Block(BlockBehaviour.Properties.of().setId(key))).value();
  }

  /** Gets or creates a fake item with the given ID */
  public static Item item(Identifier id) {
    boolean existed = BuiltInRegistries.ITEM.containsKey(id);
    Holder.Reference<Item> holder = getOrCreate(BuiltInRegistries.ITEM, id, true, key -> new Item(new Item.Properties().setId(key)));
    if (!existed) {
      // components are handed out when data loads, which a stand-in made this late missed
      holder.bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
    }
    return holder.value();
  }

  /** Gets or creates a fake fluid type with the given ID */
  public static FluidType fluidType(Identifier id) {
    return getOrCreate(NeoForgeRegistries.FLUID_TYPES, id, false, key -> new FluidType(FluidType.Properties.create())).value();
  }

  /** Gets or creates a fake fluid with the given ID */
  public static Fluid fluid(Identifier id) {
    FluidType type = fluidType(id);
    return getOrCreate(BuiltInRegistries.FLUID, id, true, key -> new UnplaceableFluid(() -> type, null)).value();
  }

  /** Gets or creates a fake mob effect with the given ID */
  public static Holder<MobEffect> effect(Identifier id) {
    return getOrCreate(BuiltInRegistries.MOB_EFFECT, id, false, key -> new MobEffect(MobEffectCategory.NEUTRAL, 0xFFFFFF) {});
  }

  /** Gets or creates a fake component with the given codec to serialize */
  @SuppressWarnings("unchecked")
  public static <T> DataComponentType<T> component(Identifier id, Codec<T> codec) {
    return (DataComponentType<T>) getOrCreate(BuiltInRegistries.DATA_COMPONENT_TYPE, id, false, key -> DataComponentType.<T>builder().persistent(codec).build()).value();
  }
}
