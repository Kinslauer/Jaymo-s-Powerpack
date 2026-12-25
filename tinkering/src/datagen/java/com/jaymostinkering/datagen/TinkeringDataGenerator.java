package com.jaymostinkering.datagen;

import com.google.gson.JsonElement;
import com.jaymostinkering.neo.common.data.ExistingFileHelper;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricDynamicRegistryProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.component.DataComponentInitializers.PendingComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerCompostables;
import slimeknights.tconstruct.common.data.ConfigurationDataProvider;
import slimeknights.tconstruct.common.data.DamageTypeProvider;
import slimeknights.tconstruct.common.data.advancement.AdvancementsProvider;
import slimeknights.tconstruct.common.data.advancement.FunctionProvider;
import slimeknights.tconstruct.common.data.loot.AdvancementLootTableProvider;
import slimeknights.tconstruct.common.data.loot.BlockLootTableProvider;
import slimeknights.tconstruct.common.data.loot.EntityLootTableProvider;
import slimeknights.tconstruct.common.data.loot.GlobalLootModifiersProvider;
import slimeknights.tconstruct.common.data.loot.LootTableInjectionProvider;
import slimeknights.tconstruct.common.data.tags.BiomeTagProvider;
import slimeknights.tconstruct.common.data.tags.BlockEntityTypeTagProvider;
import slimeknights.tconstruct.common.data.tags.BlockTagProvider;
import slimeknights.tconstruct.common.data.tags.CreativeTabTagProvider;
import slimeknights.tconstruct.common.data.tags.DamageTypeTagProvider;
import slimeknights.tconstruct.common.data.tags.EnchantmentTagProvider;
import slimeknights.tconstruct.common.data.tags.EntityTypeTagProvider;
import slimeknights.tconstruct.common.data.tags.FluidTagProvider;
import slimeknights.tconstruct.common.data.tags.InstrumentTagProvider;
import slimeknights.tconstruct.common.data.tags.ItemTagProvider;
import slimeknights.tconstruct.common.data.tags.MaterialTagProvider;
import slimeknights.tconstruct.common.data.tags.MenuTypeTagProvider;
import slimeknights.tconstruct.common.data.tags.ModifierTagProvider;
import slimeknights.tconstruct.common.data.tags.PotionTagProvider;
import slimeknights.mantle.datagen.MantleFluidTransferProvider;
import slimeknights.tconstruct.fluids.data.FluidContainerTransferProvider;
import slimeknights.tconstruct.fluids.data.FluidEffectProvider;
import slimeknights.tconstruct.gadgets.data.GadgetRecipeProvider;
import slimeknights.tconstruct.shared.data.CommonRecipeProvider;
import slimeknights.tconstruct.smeltery.data.SmelteryRecipeProvider;
import slimeknights.tconstruct.tables.data.TableRecipeProvider;
import slimeknights.tconstruct.tools.data.EnchantmentToModifierProvider;
import slimeknights.tconstruct.tools.data.ModifierProvider;
import slimeknights.tconstruct.tools.data.ModifierRecipeProvider;
import slimeknights.tconstruct.tools.data.StationSlotLayoutProvider;
import slimeknights.tconstruct.tools.data.ToolDefinitionDataProvider;
import slimeknights.tconstruct.tools.data.ToolsRecipeProvider;
import slimeknights.tconstruct.tools.data.material.MaterialDataProvider;
import slimeknights.tconstruct.tools.data.material.MaterialRecipeProvider;
import slimeknights.tconstruct.tools.data.material.MaterialStatsDataProvider;
import slimeknights.tconstruct.tools.data.material.MaterialTraitsDataProvider;
import slimeknights.tconstruct.tools.data.material.TrimMaterialProvider;
import slimeknights.tconstruct.world.data.MobEquipmentProvider;
import slimeknights.tconstruct.world.data.StructureRepalleter;
import slimeknights.tconstruct.world.data.WorldRecipeProvider;
import slimeknights.tconstruct.world.data.WorldgenProvider;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Runs every Tinkers' Construct data provider on Fabric's data generator ({@code gradlew runDatagen}), in place of the
 * NeoForge gather-data listeners each module had. The output lands in {@code src/main/generated}.
 */
public class TinkeringDataGenerator implements DataGeneratorEntrypoint {
  private static final ExistingFileHelper FILES = ExistingFileHelper.INSTANCE;

  @Override
  public void buildRegistry(RegistrySetBuilder builder) {
    DamageTypeProvider.register(builder);
    TrimMaterialProvider.register(builder);
    WorldgenProvider.register(builder);
  }

  @Override
  public void onInitializeDataGenerator(FabricDataGenerator generator) {
    // items have no components until a world loads; the recipe and tool providers make stacks, so bind them now
    BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(generator.getRegistries().join()).forEach(PendingComponents::apply);

    FabricDataGenerator.Pack pack = generator.createPack();

    // registry entries
    pack.addProvider(TinkerRegistryEntries::new);
    pack.addProvider(CompostChances::new);

    // tags
    BlockTagProvider blockTags = pack.addProvider((output, registries) -> new BlockTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new ItemTagProvider(output, registries, blockTags.contentsGetter(), FILES));
    pack.addProvider((output, registries) -> new FluidTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new EntityTypeTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new BlockEntityTypeTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new BiomeTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new EnchantmentTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new MenuTypeTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new PotionTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new CreativeTabTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new InstrumentTagProvider(output, registries, FILES));
    pack.addProvider((output, registries) -> new DamageTypeTagProvider(output, registries, FILES));
    pack.addProvider((FabricDataGenerator.Pack.Factory<MaterialTagProvider>) output -> new MaterialTagProvider(output, FILES));
    pack.addProvider((FabricDataGenerator.Pack.Factory<ModifierTagProvider>) output -> new ModifierTagProvider(output, FILES));

    // loot, advancements and settings
    pack.addProvider(BlockLootTableProvider::new);
    pack.addProvider(EntityLootTableProvider::new);
    pack.addProvider(AdvancementLootTableProvider::new);
    pack.addProvider(AdvancementsProvider::new);
    pack.addProvider(GlobalLootModifiersProvider::new);
    pack.addProvider(LootTableInjectionProvider::new);
    pack.addProvider((FabricDataGenerator.Pack.Factory<ConfigurationDataProvider>) ConfigurationDataProvider::new);
    pack.addProvider((FabricDataGenerator.Pack.Factory<FunctionProvider>) FunctionProvider::new);

    // recipes
    pack.addProvider(CommonRecipeProvider::new);
    pack.addProvider(TableRecipeProvider::new);
    pack.addProvider(GadgetRecipeProvider::new);
    pack.addProvider(WorldRecipeProvider::new);
    pack.addProvider(SmelteryRecipeProvider::new);
    pack.addProvider(ToolsRecipeProvider::new);
    pack.addProvider(MaterialRecipeProvider::new);
    pack.addProvider(ModifierRecipeProvider::new);

    // tools, materials and modifiers
    MaterialDataProvider materials = pack.addProvider((FabricDataGenerator.Pack.Factory<MaterialDataProvider>) MaterialDataProvider::new);
    pack.addProvider((FabricDataGenerator.Pack.Factory<MaterialStatsDataProvider>) output -> new MaterialStatsDataProvider(output, materials));
    pack.addProvider((FabricDataGenerator.Pack.Factory<MaterialTraitsDataProvider>) output -> new MaterialTraitsDataProvider(output, materials));
    pack.addProvider(ToolDefinitionDataProvider::new);
    pack.addProvider((FabricDataGenerator.Pack.Factory<StationSlotLayoutProvider>) StationSlotLayoutProvider::new);
    pack.addProvider(ModifierProvider::new);
    pack.addProvider((FabricDataGenerator.Pack.Factory<EnchantmentToModifierProvider>) EnchantmentToModifierProvider::new);

    // fluids and mobs
    pack.addProvider(FluidContainerTransferProvider::new);
    // Mantle's own bottle, bowl and potion transfers; its tags stay hand-kept, see tag_seeds
    pack.addProvider(MantleFluidTransferProvider::new);
    pack.addProvider(FluidEffectProvider::new);
    pack.addProvider(MobEquipmentProvider::new);

    // slime islands
    pack.addProvider((FabricDataGenerator.Pack.Factory<StructureRepalleter>) StructureRepalleter::new);
  }

  /** Writes the damage types, trim materials and world generation added in {@link #buildRegistry(RegistrySetBuilder)} */
  private static class TinkerRegistryEntries extends FabricDynamicRegistryProvider {
    TinkerRegistryEntries(FabricPackOutput output, CompletableFuture<Provider> registries) {
      super(output, registries);
    }

    @Override
    protected void configure(Provider registries, Entries entries) {
      addOurs(registries, entries, Registries.DAMAGE_TYPE);
      addOurs(registries, entries, Registries.TRIM_MATERIAL);
      addOurs(registries, entries, Registries.FEATURE);
      addOurs(registries, entries, Registries.PLACED_FEATURE);
      addOurs(registries, entries, Registries.STRUCTURE);
      addOurs(registries, entries, Registries.STRUCTURE_SET);
    }

    private static <T> void addOurs(Provider registries, Entries entries, ResourceKey<Registry<T>> registry) {
      HolderLookup.RegistryLookup<T> lookup = registries.lookupOrThrow(registry);
      lookup.listElementIds()
            .filter(key -> TConstruct.MOD_ID.equals(key.identifier().getNamespace()))
            .forEach(key -> entries.add(lookup, key));
    }

    @Override
    public String getName() {
      return "Tinkers' Construct registry entries";
    }
  }

  /** Writes the two compost chances vanilla has no entry for, see {@link TinkerCompostables} */
  private record CompostChances(PackOutput output, CompletableFuture<Provider> registries) implements DataProvider {
    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
      return registries.thenCompose(lookup -> {
        HolderLookup.RegistryLookup<Block> blocks = lookup.lookupOrThrow(Registries.BLOCK);
        PackOutput.PathProvider paths = output.createRegistryElementsPathProvider(Registries.CONTEXT_INT_PROVIDER);
        Map<ResourceKey<ContextIntProvider>,Integer> chances = Map.of(TinkerCompostables.CHANCE_35, 35, TinkerCompostables.CHANCE_40, 40);
        List<CompletableFuture<?>> saves = chances.entrySet().stream().<CompletableFuture<?>>map(entry -> {
          JsonElement json = ContextIntProviders.DIRECT_CODEC
            .encodeStart(lookup.createSerializationContext(JsonOps.INSTANCE), ContextIntProviders.compostable(blocks, entry.getValue()))
            .getOrThrow();
          Path path = paths.json(entry.getKey().identifier());
          return DataProvider.saveStable(cache, json, path);
        }).toList();
        return CompletableFuture.allOf(saves.toArray(CompletableFuture[]::new));
      });
    }

    @Override
    public String getName() {
      return "Tinkers' Construct compost chances";
    }
  }
}
