package slimeknights.tconstruct.fluids;

import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

import java.util.List;

/** Fluid item behaviour that 26.3 keeps in item components, and the fluid cannon helmet */
public class FluidEvents {
  private FluidEvents() {}

  /** Burn time of a blazing blood bucket, a data file beside vanilla's lava bucket time */
  public static final ResourceKey<ContextIntProvider> BLAZING_BLOOD_BURN_TIME = ResourceKey.create(Registries.CONTEXT_INT_PROVIDER, TConstruct.getResource("cooking/time_blazing_blood_bucket"));

  /** Makes blazing blood buckets furnace fuel: 150% of a lava bucket, compare to casting blaze rods, which cast into 120% */
  public static void register() {
    DefaultItemComponentEvents.MODIFY.register(context -> context.modify(TinkerFluids.blazingBlood.asItem(),
      builder -> builder.set(DataComponents.COOKING_FUEL, new CookingFuel(ResolvableInt.fromKey(BLAZING_BLOOD_BURN_TIME), ResolvableFloat.fromKey(ContextFloatProviders.COOKING_DEFAULT_SPEED_MULTIPLIER)))));
    // fluid cannons can be worn on the head, as carved pumpkins are
    DefaultItemComponentEvents.MODIFY.register(context -> {
      for (Block cannon : List.of(TinkerSmeltery.searedFluidCannon.get(), TinkerSmeltery.scorchedFluidCannon.get(), TinkerSmeltery.endFluidCannon.get())) {
        context.modify(cannon.asItem(), builder -> builder.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setSwappable(false).build()));
      }
    });
  }
}
