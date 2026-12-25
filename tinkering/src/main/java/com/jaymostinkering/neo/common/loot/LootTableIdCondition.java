package com.jaymostinkering.neo.common.loot;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jspecify.annotations.Nullable;

/**
 * Passes when the drops being changed came from the named loot table, as NeoForge's {@code neoforge:loot_table_id}.
 * Only global loot modifiers can use it: the table is known only while {@link LootModifierManager} runs them.
 */
public record LootTableIdCondition(Identifier targetLootTableId) implements LootItemCondition {
  public static final MapCodec<LootTableIdCondition> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
    Identifier.CODEC.fieldOf("loot_table_id").forGetter(LootTableIdCondition::targetLootTableId)
  ).apply(instance, LootTableIdCondition::new));

  /** The table whose drops the loot modifiers are changing on this thread right now */
  private static final ThreadLocal<@Nullable Identifier> QUERIED = new ThreadLocal<>();

  /** Called by the loot modifier manager around each run of the modifiers */
  static void setQueried(@Nullable Identifier table) {
    if (table == null) {
      QUERIED.remove();
    } else {
      QUERIED.set(table);
    }
  }

  @Override
  public MapCodec<LootTableIdCondition> codec() {
    return MAP_CODEC;
  }

  @Override
  public boolean test(LootContext context) {
    return targetLootTableId.equals(QUERIED.get());
  }

  public static Builder builder(Identifier targetLootTableId) {
    return new Builder(targetLootTableId);
  }

  public static class Builder implements LootItemCondition.Builder {
    private final Identifier targetLootTableId;

    public Builder(Identifier targetLootTableId) {
      this.targetLootTableId = targetLootTableId;
    }

    @Override
    public LootItemCondition build() {
      return new LootTableIdCondition(targetLootTableId);
    }
  }
}
