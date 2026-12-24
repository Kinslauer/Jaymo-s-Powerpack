package slimeknights.tconstruct.common;

import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.component.Compostable;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.gadgets.TinkerGadgets;
import slimeknights.tconstruct.world.TinkerWorld;

/**
 * What Tinkers' plants and cakes add to a composter. An item's compost chance is one of its components, naming a
 * number in the datapack registry; the chances vanilla has no number for are Tinkers' own, written by the data generators.
 */
public final class TinkerCompostables {
  private TinkerCompostables() {}

  /** 35% chance of a layer */
  public static final ResourceKey<ContextIntProvider> CHANCE_35 = key("compostable/chance_35");
  /** 40% chance of a layer */
  public static final ResourceKey<ContextIntProvider> CHANCE_40 = key("compostable/chance_40");

  private static ResourceKey<ContextIntProvider> key(String name) {
    return ResourceKey.create(Registries.CONTEXT_INT_PROVIDER, TConstruct.getResource(name));
  }

  /** Gives the items their compost chances; call once when the mod starts */
  public static void init() {
    DefaultItemComponentEvents.MODIFY.register(context -> {
      // gadgets
      TinkerGadgets.cake.forEach(block -> compost(context, block, ContextIntProviders.COMPOSTABLE_ALWAYS_ADD_ONE));
      compost(context, TinkerGadgets.magmaCake, ContextIntProviders.COMPOSTABLE_ALWAYS_ADD_ONE);
      // world
      TinkerWorld.slimeLeaves.forEach((type, block) -> compost(context, block, type.isNether() ? ContextIntProviders.COMPOSTABLE_MEDIUM_HIGH : CHANCE_35));
      TinkerWorld.slimeSapling.forEach(block -> compost(context, block, CHANCE_35));
      TinkerWorld.slimeTallGrass.forEach(block -> compost(context, block, CHANCE_35));
      TinkerWorld.slimeFern.forEach(block -> compost(context, block, ContextIntProviders.COMPOSTABLE_MEDIUM));
      TinkerWorld.slimeGrassSeeds.forEach(item -> compost(context, item, CHANCE_35));
      compost(context, TinkerWorld.skySlimeVine, ContextIntProviders.COMPOSTABLE_LOW_MEDIUM);
      compost(context, TinkerWorld.enderSlimeVine, ContextIntProviders.COMPOSTABLE_LOW_MEDIUM);
      compost(context, TinkerWorld.enderbarkRoots, CHANCE_40);
    });
  }

  private static void compost(DefaultItemComponentEvents.ModifyContext context, ItemLike item, ResourceKey<ContextIntProvider> layers) {
    context.modify(item.asItem(), builder -> builder.set(DataComponents.COMPOSTABLE, new Compostable(layers)));
  }
}
