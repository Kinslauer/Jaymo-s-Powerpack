package com.jaymostinkering.neo.common.loot;

import com.mojang.datafixers.Products;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.function.Predicate;

/** A loot modifier with loot conditions, as NeoForge's LootModifier */
public abstract class LootModifier implements IGlobalLootModifier {
  protected final LootItemCondition[] conditions;
  private final Predicate<LootContext> combinedConditions;

  protected LootModifier(LootItemCondition[] conditions) {
    this.conditions = conditions;
    this.combinedConditions = context -> {
      for (LootItemCondition condition : conditions) {
        if (!condition.test(context)) {
          return false;
        }
      }
      return true;
    };
  }

  /** Starts a record codec with the conditions field */
  protected static <T extends LootModifier> Products.P1<RecordCodecBuilder.Mu<T>, LootItemCondition[]> codecStart(RecordCodecBuilder.Instance<T> instance) {
    return instance.group(LOOT_CONDITIONS_CODEC.fieldOf("conditions").forGetter(lm -> lm.conditions));
  }

  @Override
  public final ObjectArrayList<ItemStack> apply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
    return this.combinedConditions.test(context) ? this.doApply(generatedLoot, context) : generatedLoot;
  }

  /** Changes the drops once the conditions pass */
  protected abstract ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context);
}
