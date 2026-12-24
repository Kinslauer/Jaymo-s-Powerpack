package com.jaymostinkering.neo.data.recipes;

import com.jaymostinkering.neo.common.conditions.ICondition;
import com.jaymostinkering.neo.common.conditions.NeoForgeConditions;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.triggers.Criterion;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.advancements.triggers.InventoryChangeTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.ItemLike;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * A recipe data provider in the shape Mantle and Tinkers' Construct were written against: one class that is given an
 * output and fills it, with static criterion helpers. Underneath it runs as a Fabric recipe provider.
 */
public abstract class RecipeProvider extends FabricRecipeProvider {
  /**
   * Item lookup the vanilla recipe builders are created with. The lookup of the running provider when there is one
   * (it makes tags that don't hold anything yet), the game's item registry otherwise.
   */
  private static volatile @Nullable HolderGetter<Item> items;

  protected RecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    super((FabricPackOutput) output, registries);
  }

  /** Adds this provider's recipes to the output */
  protected abstract void buildRecipes(RecipeOutput output, HolderLookup.Provider registries);

  @Override
  protected net.minecraft.data.recipes.RecipeProvider createRecipeProvider(HolderLookup.Provider registries, BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements) {
    return new net.minecraft.data.recipes.RecipeProvider(recipes, advancements) {
      @Override
      public void buildRecipes() {
        items = recipes.lookup(Registries.ITEM);
        RecipeProvider.this.buildRecipes(new Output(this.output, List.of()), registries);
      }
    };
  }

  @Override
  protected Identifier getRecipeIdentifier(Identifier identifier) {
    // recipes keep the namespace they are saved with; the generators also write recipes for other mods' namespaces
    return identifier;
  }

  /** The item lookup for vanilla recipe builders */
  public static HolderGetter<Item> items() {
    HolderGetter<Item> lookup = items;
    return lookup != null ? lookup : BuiltInRegistries.ITEM;
  }

  /** Criterion for holding the item */
  public static Criterion<InventoryChangeTrigger.TriggerInstance> has(ItemLike item) {
    return inventoryTrigger(ItemPredicate.Builder.item().of(items(), item));
  }

  /** Criterion for holding an item in the tag */
  public static Criterion<InventoryChangeTrigger.TriggerInstance> has(TagKey<Item> tag) {
    return inventoryTrigger(ItemPredicate.Builder.item().of(items(), tag));
  }

  /** Criterion for holding items matching each of the predicates */
  public static Criterion<InventoryChangeTrigger.TriggerInstance> inventoryTrigger(ItemPredicate.Builder... predicates) {
    return net.minecraft.data.recipes.RecipeProvider.inventoryTrigger(predicates);
  }

  /** Criterion for holding items matching each of the predicates */
  public static Criterion<InventoryChangeTrigger.TriggerInstance> inventoryTrigger(ItemPredicate... predicates) {
    return net.minecraft.data.recipes.RecipeProvider.inventoryTrigger(predicates);
  }

  /** Criterion name for holding the item */
  public static String getHasName(ItemLike item) {
    return net.minecraft.data.recipes.RecipeProvider.getHasName(item);
  }

  /** The path of the item's id */
  public static String getItemName(ItemLike item) {
    return net.minecraft.data.recipes.RecipeProvider.getItemName(item);
  }

  /** Output that adds its load conditions to every recipe and its unlock advancement */
  private final class Output implements RecipeOutput {
    private final net.minecraft.data.recipes.RecipeOutput root;
    private final List<ICondition> conditions;
    private final net.minecraft.data.recipes.RecipeOutput target;

    private Output(net.minecraft.data.recipes.RecipeOutput root, List<ICondition> conditions) {
      this.root = root;
      this.conditions = conditions;
      this.target = conditions.isEmpty() ? root : RecipeProvider.this.withConditions(root, new ResourceCondition[] {new NeoForgeConditions(conditions)});
    }

    @Override
    public void accept(ResourceKey<Recipe<?>> id, Recipe<?> recipe, @Nullable AdvancementHolder advancement) {
      target.accept(id, recipe, advancement);
    }

    @Override
    public Advancement.Builder advancement() {
      return target.advancement();
    }

    @Override
    public RecipeOutput withConditions(ICondition... added) {
      if (added.length == 0) {
        return this;
      }
      List<ICondition> all = new ArrayList<>(conditions);
      all.addAll(List.of(added));
      return new Output(root, List.copyOf(all));
    }

    @Override
    public <S> HolderGetter<S> lookup(ResourceKey<? extends Registry<? extends S>> key) {
      return target.lookup(key);
    }

    @Deprecated
    @Override
    public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
      return target.listContextElements(key);
    }
  }
}
