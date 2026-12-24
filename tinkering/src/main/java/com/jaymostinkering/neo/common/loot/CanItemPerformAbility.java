package com.jaymostinkering.neo.common.loot;

import com.jaymostinkering.neo.common.ItemAbility;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Set;

/** Passes when the tool in the loot context can do the ability, as NeoForge's {@code neoforge:can_item_perform_ability} */
public record CanItemPerformAbility(ItemAbility ability) implements LootItemCondition {
  public static final MapCodec<CanItemPerformAbility> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
    ItemAbility.CODEC.fieldOf("ability").forGetter(CanItemPerformAbility::ability)
  ).apply(instance, CanItemPerformAbility::new));

  @Override
  public MapCodec<CanItemPerformAbility> codec() {
    return MAP_CODEC;
  }

  @Override
  public Set<ContextKey<?>> getReferencedContextParams() {
    return Set.of(LootContextParams.TOOL);
  }

  @Override
  public boolean test(LootContext context) {
    ItemInstance tool = context.getOptional(LootContextParams.TOOL);
    return tool instanceof ItemStack stack && ItemAbility.canPerform(stack, ability);
  }

  public static LootItemCondition.Builder canItemPerformAbility(ItemAbility ability) {
    return () -> new CanItemPerformAbility(ability);
  }
}
