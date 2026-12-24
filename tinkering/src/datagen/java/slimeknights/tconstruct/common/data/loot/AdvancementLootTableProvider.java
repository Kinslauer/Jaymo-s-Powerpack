package slimeknights.tconstruct.common.data.loot;

import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.SimpleFabricLootTableSubProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.shared.TinkerCommons;

import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

public class AdvancementLootTableProvider extends SimpleFabricLootTableSubProvider {
  public AdvancementLootTableProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    super(output, registries, LootContextParamSets.ADVANCEMENT_REWARD);
  }

  @Override
  public void run() {}

  @Override
  public void generate(BiConsumer<ResourceKey<LootTable>, LootTable.Builder> consumer) {
    consumer.accept(
      ResourceKey.create(Registries.LOOT_TABLE, TConstruct.getResource("gameplay/starting_book")),
      LootTable.lootTable().withPool(LootPool.lootPool().setRolls(ContextIntProviders.exactly(1)).add(LootItem.lootTableItem(TinkerCommons.materialsAndYou)))
    );
  }
}
