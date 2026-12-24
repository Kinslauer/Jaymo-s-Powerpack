package slimeknights.tconstruct.world.data;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import com.jaymostinkering.neo.common.conditions.ModLoadedCondition;
import slimeknights.mantle.data.predicate.item.ItemPredicate;
import slimeknights.mantle.recipe.helper.ItemOutput;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.data.FakeRegistryEntry;
import slimeknights.tconstruct.library.data.tinkering.AbstractMobEquipmentProvider;
import slimeknights.tconstruct.library.materials.RandomMaterial;
import slimeknights.tconstruct.plugin.ModIds;
import slimeknights.tconstruct.tools.TinkerTools;

import java.util.concurrent.CompletableFuture;

/** Provider for custom mob equipment */
public class MobEquipmentProvider extends AbstractMobEquipmentProvider {
  public MobEquipmentProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    super(output, registries, TConstruct.MOD_ID);
  }

  @Override
  protected void addEquipment(HolderLookup.Provider registries) {
    RandomMaterial random = RandomMaterial.ancient();

    // piglins spawn with battle signs
    equip("piglins", TinkerTags.EntityTypes.SPAWNS_WITH_BATTLE_SIGN)
      .slot(EquipmentSlot.MAINHAND)
      // only replace golden weapons, never a crossbow
      .match(ItemPredicate.set(Items.GOLDEN_SWORD, Items.GOLDEN_AXE))
      .tool(TinkerTools.battlesign)
      .material(random, random);
    // want different fluid lists for wither skeletons vs drowned
    equip("drowned", TinkerTags.EntityTypes.SPAWNS_WITH_SWASHER_DROWNED)
      .slot(EquipmentSlot.MAINHAND)
      // only replace empty hand
      .match(ItemPredicate.set(Items.AIR))
      .tool(TinkerTools.swasher)
      .fluidTag(TinkerTags.Fluids.DROWNED_SWASHER)
      .material(random, random, random);
    equip("wither_skeleton", TinkerTags.EntityTypes.SPAWNS_WITH_SWASHER_WITHER_SKELETON)
      .slot(EquipmentSlot.MAINHAND)
      .tool(TinkerTools.swasher)
      .fluidTag(TinkerTags.Fluids.WITHER_SKELETON_SWASHER)
      .material(random, random, random);
    // zombies spawn with melting pans
    equip("melting_pan", TinkerTags.EntityTypes.SPAWNS_WITH_MELTING_PAN)
      .slot(EquipmentSlot.OFFHAND)
      .tool(TinkerTools.meltingPan)
      .material(random, random);
    // evil villagers spawn with war picks
    equip("war_pick", TinkerTags.EntityTypes.SPAWNS_WITH_WAR_PICK)
      .slot(EquipmentSlot.MAINHAND)
      .tool(TinkerTools.warPick)
      .material(random, random, random);
    // twilight forest compat
    equip("minotaur", Identifier.fromNamespaceAndPath(ModIds.TWILIGHT_FOREST, "minotaur"), new ModLoadedCondition(ModIds.TWILIGHT_FOREST))
      .slot(EquipmentSlot.MAINHAND)
      .tool(ItemOutput.fromItem(FakeRegistryEntry.item(TinkerTools.minotaurAxe.getId())))
      .material(random, random, random);
  }

  @Override
  public String getName() {
    return "Tinkers' Construct mob equipment";
  }
}
