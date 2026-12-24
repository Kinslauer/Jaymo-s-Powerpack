package slimeknights.tconstruct.common.data;

import net.minecraft.data.DataProvider;
import java.nio.file.Path;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.PackOutput;
import net.minecraft.data.PackOutput.Target;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import com.jaymostinkering.neo.common.Tags;
import slimeknights.mantle.command.RemoveRecipesCommand;
import slimeknights.mantle.data.GenericDataProvider;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.item.ItemPredicate;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.json.predicate.TinkerPredicate;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Data generator for someone-off JSON files used for command configuration */
public class ConfigurationDataProvider extends GenericDataProvider {
  private final Map<Identifier, JsonObject> configuration = new LinkedHashMap<>();
  /** Data folder, as these files sit straight under their namespace and a path provider always adds a folder */
  private final Path dataRoot;

  public ConfigurationDataProvider(PackOutput output) {
    super(output, Target.DATA_PACK, "");
    this.dataRoot = output.getOutputFolder(Target.DATA_PACK);
  }

  @Override
  public CompletableFuture<?> run(CachedOutput output) {
    // recipe removal preset that makes ingots not smeltable in furnaces
    JsonObject removeIngots = removePreset("ingot_smelting");
    item(removeIngots, "result", ItemPredicate.and(
      ItemPredicate.tag(Tags.Items.INGOTS),
      ItemPredicate.set(Items.BRICK, TinkerSmeltery.searedBrick.get(), TinkerSmeltery.scorchedBrick.get()).inverted(),
      TinkerPredicate.CASTABLE
    ));
    item(removeIngots, "input", ItemPredicate.ANY);
    recipeType(removeIngots, RecipeType.SMELTING, RecipeType.BLASTING);

    // recipe removal preset that makes nuggets not smeltable in furnaces, recycle in the smeltery!
    JsonObject removeNuggets = removePreset("nugget_smelting");
    item(removeNuggets, "result", ItemPredicate.and(
      ItemPredicate.tag(Tags.Items.NUGGETS),
      TinkerPredicate.CASTABLE
    ));
    item(removeNuggets, "input", ItemPredicate.ANY);
    recipeType(removeNuggets, RecipeType.SMELTING, RecipeType.BLASTING);

    // preset to remove vanilla tool crafting
    JsonObject removeVanillaTools = removePreset("vanilla_tools");
    item(removeVanillaTools, "result", ItemPredicate.and(
      ItemPredicate.or(
        ItemPredicate.tag(ItemTags.PICKAXES),
        ItemPredicate.tag(ItemTags.AXES),
        ItemPredicate.tag(ItemTags.SHOVELS),
        ItemPredicate.tag(ItemTags.SWORDS),
        ItemPredicate.tag(ItemTags.HOES),
        ItemPredicate.tag(Tags.Items.TOOLS_SHIELD),
        ItemPredicate.tag(Tags.Items.TOOLS_BOW),
        ItemPredicate.tag(Tags.Items.TOOLS_CROSSBOW),
        ItemPredicate.tag(Tags.Items.TOOLS_FISHING_ROD),
        ItemPredicate.tag(Tags.Items.ARMORS),
        ItemPredicate.set(Items.FLINT_AND_STEEL, Items.SHEARS, Items.BRUSH)
      ),
      ItemPredicate.tag(TinkerTags.Items.MODIFIABLE).inverted()
    ));
    item(removeVanillaTools, "input", ItemPredicate.ANY);
    recipeType(removeVanillaTools, RecipeType.CRAFTING);

    // preset to remove netherite smithing
    JsonObject removeNetheriteSmithing = removePreset("netherite_smithing");
    item(removeNetheriteSmithing, "result", ItemPredicate.set(
      Items.NETHERITE_PICKAXE, Items.NETHERITE_AXE, Items.NETHERITE_SHOVEL, Items.NETHERITE_SWORD, Items.NETHERITE_HOE,
      Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS
    ));
    item(removeNetheriteSmithing, "input", ItemPredicate.ANY);
    recipeType(removeNetheriteSmithing, RecipeType.SMITHING);

    // save all JSON
    return allOf(configuration.entrySet().stream().map(entry -> DataProvider.saveStable(output, entry.getValue(), entry.getKey().withSuffix(".json").resolveAgainst(dataRoot))));
  }

  @Override
  public String getName() {
    return "Tinkers' Construct Configuration Data Provider";
  }

  /** Gets or creates a config object */
  private JsonObject config(Identifier location) {
    String path = location.getPath();
    return configuration.computeIfAbsent(location.withPath(path.substring(0, path.length() - ".json".length())), p -> new JsonObject());
  }

  /** Gets or creates a config object for a recipe removal preset */
  private JsonObject removePreset(String name) {
    return config(RemoveRecipesCommand.PRESETS.idToFile(TConstruct.getResource(name)));
  }

  /** Adds an item predicate */
  private static void item(JsonObject json, String key, IJsonPredicate<Item> value) {
    json.add(key, ItemPredicate.LOADER.serialize(value));
  }

  /** Adds recipe types */
  private static void recipeType(JsonObject json, RecipeType<?>... types) {
    json.add("recipe_type", RemoveRecipesCommand.RECIPE_TYPES.serialize(List.of(types)));
  }
}
