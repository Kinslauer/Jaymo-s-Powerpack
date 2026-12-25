package com.jaymostinkering;

import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.material.Fluid;

import slimeknights.mantle.fluid.tooltip.FluidUnitList;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.mantle.recipe.helper.RecipeLookup;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.mantle.recipe.input.SingleItemInput;
import slimeknights.tconstruct.library.materials.MaterialId;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.recipe.worktable.IModifierWorktableRecipe;
import slimeknights.tconstruct.tools.data.ModifierIds;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.material.MaterialRecipe;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stat.ToolStats;
import slimeknights.tconstruct.tools.TinkerTools;
import slimeknights.tconstruct.tools.data.material.MaterialIds;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Stage 2 of the Tinkers' Construct port (Andy, 2026-12-24 "Finish it all"): Tinkers' data as the game holds it once
 * loaded. Recipes of Tinkers' and Mantle's kinds are sent to every player that joins, so each must write to the
 * network and read back; one that cannot would drop the player from the server. Every creative tab fills.
 */
public final class TinkerDataTests {
  private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
    if (!ok) {
      throw helper.assertionException(what, args);
    }
  }

  @GameTest
  public void recipesSurviveTheNetwork(GameTestHelper helper) {
    List<String> failures = new ArrayList<>();
    int checked = 0;
    for (RecipeHolder<?> holder : helper.getLevel().getServer().getRecipeManager().getRecipes()) {
      Recipe<?> recipe = holder.value();
      Identifier serializer = BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer());
      if (serializer == null || !(serializer.getNamespace().equals("tconstruct") || serializer.getNamespace().equals("mantle"))) {
        continue;
      }
      checked++;
      RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
      try {
        roundTrip(buffer, recipe);
        if (buffer.readableBytes() != 0) {
          failures.add(holder.id().identifier() + " (" + serializer + ") left " + buffer.readableBytes() + " bytes unread");
        }
      } catch (RuntimeException e) {
        failures.add(holder.id().identifier() + " (" + serializer + "): " + e);
      } finally {
        buffer.release();
      }
    }
    check(helper, checked > 1000, "Only %s Tinkers' recipes are loaded", checked);
    check(helper, failures.isEmpty(), "%s of %s recipes do not survive the network, first: %s", failures.size(), checked, String.join(" | ", failures.subList(0, Math.min(8, failures.size()))));
    helper.succeed();
  }

  /** Opening the creative inventory fills every tab; a tab that is handed the same stack twice stops the game. */
  @GameTest
  public void creativeTabsFill(GameTestHelper helper) {
    CreativeModeTab.ItemDisplayParameters parameters = new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true, helper.getLevel().registryAccess());
    int tabs = 0;
    for (Map.Entry<ResourceKey<CreativeModeTab>, CreativeModeTab> entry : BuiltInRegistries.CREATIVE_MODE_TAB.entrySet()) {
      if (!entry.getKey().identifier().getNamespace().equals("tconstruct")) {
        continue;
      }
      tabs++;
      CreativeModeTab tab = entry.getValue();
      try {
        tab.buildContents(parameters);
      } catch (RuntimeException e) {
        throw helper.assertionException("Creative tab %s does not fill: %s", entry.getKey().identifier(), e);
      }
      check(helper, !tab.getDisplayItems().isEmpty(), "Creative tab %s is empty", entry.getKey().identifier());
      for (ItemStack stack : tab.getDisplayItems()) {
        check(helper, !stack.isEmpty(), "Creative tab %s lists an empty stack", entry.getKey().identifier());
      }
    }
    check(helper, tabs >= 5, "Only %s Tinkers' creative tabs are registered", tabs);
    helper.succeed();
  }

  /**
   * Everything Tinkers' lists in its creative tabs is the same stack after it is sent to a player and after it is
   * saved: a component that reads back differently, or that does not compare by value, changes the item in the hand.
   */
  @GameTest
  public void tabStacksSurviveSendingAndSaving(GameTestHelper helper) {
    CreativeModeTab.ItemDisplayParameters parameters = new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true, helper.getLevel().registryAccess());
    var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
    List<String> failures = new ArrayList<>();
    int checked = 0;
    for (Map.Entry<ResourceKey<CreativeModeTab>, CreativeModeTab> entry : BuiltInRegistries.CREATIVE_MODE_TAB.entrySet()) {
      if (!entry.getKey().identifier().getNamespace().equals("tconstruct")) {
        continue;
      }
      entry.getValue().buildContents(parameters);
      for (ItemStack stack : entry.getValue().getDisplayItems()) {
        checked++;
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
          ItemStack.STREAM_CODEC.encode(buffer, stack);
          ItemStack sent = ItemStack.STREAM_CODEC.decode(buffer);
          if (!ItemStack.isSameItemSameComponents(stack, sent)) {
            failures.add(stack.getItem() + " sent: " + stack.getComponentsPatch() + " became " + sent.getComponentsPatch());
            continue;
          }
          ItemStack loaded = ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, stack).getOrThrow()).getOrThrow();
          if (!ItemStack.isSameItemSameComponents(stack, loaded)) {
            failures.add(stack.getItem() + " saved: " + stack.getComponentsPatch() + " became " + loaded.getComponentsPatch());
          }
        } catch (RuntimeException e) {
          failures.add(stack.getItem() + " " + stack.getComponentsPatch() + ": " + e);
        } finally {
          buffer.release();
        }
      }
    }
    check(helper, checked > 1000, "Only %s stacks are listed in Tinkers' creative tabs", checked);
    check(helper, failures.isEmpty(), "%s of %s creative tab stacks change when sent or saved, first: %s", failures.size(), checked, String.join(" | ", failures.subList(0, Math.min(4, failures.size()))));
    helper.succeed();
  }

  /** A tool built from materials keeps them, takes its stats from them, and differs from the same tool in other materials. */
  @GameTest
  public void toolsKeepTheirMaterials(GameTestHelper helper) {
    check(helper, MaterialRegistry.isFullyLoaded(), "Materials are not loaded");
    check(helper, MaterialRegistry.getVisibleMaterials().size() > 40, "Only %s materials are loaded", MaterialRegistry.getVisibleMaterials().size());
    ItemStack iron = ToolBuildHandler.createSingleMaterial(TinkerTools.pickaxe.get(), MaterialRegistry.getHolder(MaterialIds.iron));
    ItemStack copper = ToolBuildHandler.createSingleMaterial(TinkerTools.pickaxe.get(), MaterialRegistry.getHolder(MaterialIds.copper));
    check(helper, !iron.isEmpty() && !copper.isEmpty(), "A pickaxe cannot be built from iron or copper");
    ToolStack tool = ToolStack.from(iron);
    check(helper, tool.getMaterials().size() == 3, "The iron pickaxe has %s materials: %s", tool.getMaterials().size(), tool.getMaterials());
    check(helper, tool.getMaterial(0).serializedId().equals(MaterialIds.iron), "The iron pickaxe head is %s", tool.getMaterial(0).serializedId());
    check(helper, tool.getStats().getInt(ToolStats.DURABILITY) > 100, "The iron pickaxe has %s durability", tool.getStats().getInt(ToolStats.DURABILITY));
    check(helper, !ItemStack.isSameItemSameComponents(iron, copper), "Iron and copper pickaxes are the same stack: %s", iron.getComponentsPatch());
    // what was built reads back from the stack alone, as it does after a save or a trip over the network
    ToolStack copy = ToolStack.from(iron.copy());
    check(helper, copy.getMaterials().equals(tool.getMaterials()), "A copied pickaxe has the materials %s", copy.getMaterials());
    helper.succeed();
  }

  /**
   * A tool with modifiers added at the anvil reaches the player whole: what the player holds must list the same
   * modifiers and stats the server holds, or screens such as the modifier worktable work on a different tool.
   */
  @GameTest
  public void modifiedToolsReachThePlayerWhole(GameTestHelper helper) {
    ItemStack stack = ToolBuildHandler.createSingleMaterial(TinkerTools.pickaxe.get(), MaterialRegistry.getHolder(MaterialIds.iron));
    ToolStack tool = ToolStack.from(stack);
    tool.addModifierAmount(ModifierIds.haste, 16, 45);
    tool.addModifier(ModifierIds.diamond, 1);
    check(helper, tool.getModifierLevel(ModifierIds.haste) == 1 && tool.getModifierLevel(ModifierIds.diamond) == 1, "Haste and diamond were not added: %s", tool.getModifiers().modifiers());
    RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
    try {
      ItemStack.STREAM_CODEC.encode(buffer, stack);
      ItemStack sent = ItemStack.STREAM_CODEC.decode(buffer);
      check(helper, ItemStack.isSameItemSameComponents(stack, sent), "The pickaxe changes when sent: %s became %s", stack.getComponentsPatch(), sent.getComponentsPatch());
      ToolStack received = ToolStack.from(sent);
      check(helper, received.getCraftedModifiers().modifiers().equals(tool.getCraftedModifiers().modifiers()), "The sent pickaxe has the added modifiers %s", received.getCraftedModifiers().modifiers());
      check(helper, received.getModifiers().modifiers().equals(tool.getModifiers().modifiers()), "The sent pickaxe has the modifiers %s", received.getModifiers().modifiers());
    } finally {
      buffer.release();
    }
    // and the same tool comes back from a save
    var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
    Tag saved = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
    ItemStack loaded = ItemStack.CODEC.parse(ops, saved).getOrThrow();
    check(helper, ItemStack.isSameItemSameComponents(stack, loaded), "The pickaxe changes when saved: %s became %s", stack.getComponentsPatch(), loaded.getComponentsPatch());
    helper.succeed();
  }

  /**
   * The part builder asks which material an item is. The everyday items must answer, on the server and again from the
   * copy of the recipe a player is sent: a material recipe that reaches the player matching fewer items leaves the part
   * builder with nothing to offer for them.
   */
  @GameTest
  public void itemsAreTheirMaterials(GameTestHelper helper) {
    Map<Item, MaterialId> expected = new LinkedHashMap<>();
    expected.put(Items.OAK_PLANKS, MaterialIds.wood);
    expected.put(Items.SPRUCE_LOG, MaterialIds.wood);
    expected.put(Items.STICK, MaterialIds.wood);
    expected.put(Items.BAMBOO_PLANKS, MaterialIds.bamboo);
    expected.put(Items.COBBLESTONE, MaterialIds.rock);
    expected.put(Items.FLINT, MaterialIds.flint);
    expected.put(Items.BONE, MaterialIds.bone);
    expected.put(Items.COPPER_INGOT, MaterialIds.copper);
    expected.put(Items.IRON_INGOT, MaterialIds.iron);
    for (Map.Entry<Item, MaterialId> entry : expected.entrySet()) {
      ItemStack stack = new ItemStack(entry.getKey());
      SingleItemInput input = () -> stack;
      Optional<RecipeHolder<MaterialRecipe>> found = RecipeLookup.getRecipeFor(TinkerRecipes.materialType.get(), input, helper.getLevel());
      check(helper, found.isPresent(), "%s is no material", stack);
      MaterialRecipe recipe = found.get().value();
      check(helper, recipe.getMaterial().material().equals(entry.getValue()), "%s is the material %s, not %s", stack, recipe.getMaterial(), entry.getValue());

      RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
      try {
        MaterialRecipe sent = roundTrip(buffer, recipe);
        Set<String> before = recipe.getIngredient().items().map(h -> h.getRegisteredName()).collect(Collectors.toSet());
        Set<String> after = sent.getIngredient().items().map(h -> h.getRegisteredName()).collect(Collectors.toSet());
        check(helper, sent.getIngredient().test(stack) && before.equals(after), "The material recipe %s matches %s on the server and %s once sent", found.get().id().identifier(), before, after);
      } finally {
        buffer.release();
      }
    }
    helper.succeed();
  }

  /**
   * A modifier worktable recipe lists the modifiers it can act on. The list a player is sent must be the server's own:
   * a filter that changes on the way leaves the worktable saying a tool has nothing to work on.
   */
  @GameTest
  public void worktableRecipesKeepTheirChoices(GameTestHelper helper) {
    int checked = 0;
    boolean anyChoices = false;
    for (RecipeHolder<IModifierWorktableRecipe> holder : RecipeLookup.allOfType(helper.getLevel().getServer().getRecipeManager(), TinkerRecipes.modifierWorktableType.get())) {
      checked++;
      List<ModifierEntry> before = holder.value().getModifierOptions(null);
      anyChoices |= !before.isEmpty();
      RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
      try {
        List<ModifierEntry> after = roundTrip(buffer, holder.value()).getModifierOptions(null);
        check(helper, before.equals(after), "The worktable recipe %s offers %s modifiers on the server and %s once sent", holder.id().identifier(), before.size(), after.size());
      } finally {
        buffer.release();
      }
    }
    check(helper, checked >= 5, "Only %s modifier worktable recipes are loaded", checked);
    check(helper, anyChoices, "No modifier worktable recipe offers any modifier");
    RecipeHolder<IModifierWorktableRecipe> sponge = RecipeLookup.byKeyTyped(helper.getLevel().getServer().getRecipeManager(), TinkerRecipes.modifierWorktableType.get(), Identifier.fromNamespaceAndPath("tconstruct", "tools/modifiers/worktable/remove_modifier_sponge"));
    check(helper, sponge != null, "The wet sponge modifier removal recipe is not loaded");
    check(helper, sponge.value().getModifierOptions(null).stream().anyMatch(entry -> entry.id().equals(ModifierIds.haste)), "A wet sponge cannot remove haste: %s", sponge.value().getModifierOptions(null));
    helper.succeed();
  }

  /**
   * JEI shows recipes such as a modifier with several levels as one page each. A recipe that fails to split up is left
   * out of JEI with only a line in the log.
   */
  @GameTest
  public void multiRecipesSplitForJei(GameTestHelper helper) {
    List<String> failures = new ArrayList<>();
    int checked = 0;
    for (RecipeHolder<?> holder : helper.getLevel().getServer().getRecipeManager().getRecipes()) {
      if (holder.value() instanceof MultiNamedRecipe<?> multi) {
        checked++;
        Identifier id = holder.id().identifier();
        try {
          List<? extends NamedRecipe<?>> pages = multi.getRecipes(id, helper.getLevel().registryAccess());
          if (pages.stream().map(NamedRecipe::id).distinct().count() != pages.size()) {
            failures.add(id + ": two pages share an ID");
          }
        } catch (RuntimeException e) {
          failures.add(id + ": " + e);
        }
      }
    }
    check(helper, checked >= 100, "Only %s recipes with several pages are loaded", checked);
    check(helper, failures.isEmpty(), "Recipes JEI cannot show: %s", failures);
    helper.succeed();
  }

  /** Amounts of a fluid read in ingots, gems, slimeballs and so on only if its unit list names the fluid it is for */
  @GameTest
  public void fluidUnitsFindTheirFluids(GameTestHelper helper) {
    Map<String, Fluid> examples = Map.of(
      "metals", TinkerFluids.moltenIron.get(), "large_gems", TinkerFluids.moltenDiamond.get(), "small_gems", TinkerFluids.moltenQuartz.get(),
      "glass", TinkerFluids.moltenGlass.get(), "clay", TinkerFluids.moltenClay.get(), "slime", TinkerFluids.earthSlime.get());
    examples.forEach((name, fluid) -> {
      String path = "/assets/tconstruct/mantle/fluid_tooltips/" + name + ".json";
      try (InputStream stream = TinkerDataTests.class.getResourceAsStream(path)) {
        check(helper, stream != null, "%s is missing", path);
        FluidUnitList units = FluidUnitList.LOADABLE.convert(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)), name);
        check(helper, units.matches(fluid), "The unit list %s does not match %s", name, BuiltInRegistries.FLUID.getKey(fluid));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    });
    helper.succeed();
  }

  @SuppressWarnings("unchecked")
  private static <T extends Recipe<?>> T roundTrip(RegistryFriendlyByteBuf buffer, T recipe) {
    StreamCodec<RegistryFriendlyByteBuf, T> codec = ((RecipeSerializer<T>) recipe.getSerializer()).streamCodec();
    codec.encode(buffer, recipe);
    return codec.decode(buffer);
  }
}
