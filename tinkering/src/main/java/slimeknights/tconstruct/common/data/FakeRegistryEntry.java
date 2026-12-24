package slimeknights.tconstruct.common.data;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import slimeknights.mantle.fluid.UnplaceableFluid;

import java.util.Objects;
import java.util.function.Supplier;

/** Handles creating fake registry entries to datagen entries based on other mods */
public class FakeRegistryEntry {
  /** Creates a dummy registry entry */
  @SuppressWarnings({"deprecation", "unchecked"})
  private static <T extends R, R> T getOrCreate(Registry<R> registry, Identifier id, Supplier<T> constructor) {
    if (!registry.containsKey(id)) {
      ((MappedRegistry<?>) registry).unfreeze();
      return Registry.register(registry, id, constructor.get());
    }
    return (T) Objects.requireNonNull(registry.get(id));
  }

  /** Creates a dummy registry entry */
  @SuppressWarnings({"deprecation", "SameParameterValue"})
  private static <T> Holder<T> getOrCreateHolder(Registry<T> registry, Identifier id, Supplier<T> constructor) {
    if (!registry.containsKey(id)) {
      ((MappedRegistry<?>) registry).unfreeze();
      return Registry.registerForHolder(registry, id, constructor.get());
    }
    return registry.getHolder(id).orElseThrow();
  }

  /** Gets or creates a fake block with the given ID */
  public static Block block(Identifier id) {
    return getOrCreate(BuiltInRegistries.BLOCK, id, () -> new Block(BlockBehaviour.Properties.of()));
  }

  /** Gets or creates a fake item with the given ID */
  public static Item item(Identifier id) {
    return getOrCreate(BuiltInRegistries.ITEM, id, () -> new Item(new Item.Properties()));
  }

  /** Gets or creates a fake fluid type with the given ID */
  public static FluidType fluidType(Identifier id) {
    return getOrCreate(NeoForgeRegistries.FLUID_TYPES, id, () -> new FluidType(FluidType.Properties.create()));
  }

  /** Gets or creates a fake fluid with the given ID */
  public static Fluid fluid(Identifier id) {
    FluidType type = fluidType(id);
    return getOrCreate(BuiltInRegistries.FLUID, id, () -> new UnplaceableFluid(() -> type, null));
  }

  /** Gets or creates a fake mob effect with the given ID */
  public static Holder<MobEffect> effect(Identifier id) {
    return getOrCreateHolder(BuiltInRegistries.MOB_EFFECT, id, () -> new MobEffect(MobEffectCategory.NEUTRAL, 0xFFFFFF));
  }

  /** Gets or creates a fake entity with the given ID */
  public static EntityType<?> entity(Identifier id) {
    return getOrCreate(BuiltInRegistries.ENTITY_TYPE, id, () ->
      EntityType.Builder.of((type, level) -> {
        throw new UnsupportedOperationException("Cannot create instance of fake entity");
      }, MobCategory.MISC).build(id.toString()));
  }

  /** Gets or creates a fake component with the given codec to serialize */
  public static <T> DataComponentType<T> component(Identifier id, Codec<T> codec) {
    return getOrCreate(BuiltInRegistries.DATA_COMPONENT_TYPE, id, () -> DataComponentType.<T>builder().persistent(codec).build());
  }
}
