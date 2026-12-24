package com.jaymostinkering;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

  @SuppressWarnings("unchecked")
  private static <T extends Recipe<?>> void roundTrip(RegistryFriendlyByteBuf buffer, T recipe) {
    StreamCodec<RegistryFriendlyByteBuf, T> codec = ((RecipeSerializer<T>) recipe.getSerializer()).streamCodec();
    codec.encode(buffer, recipe);
    codec.decode(buffer);
  }
}
