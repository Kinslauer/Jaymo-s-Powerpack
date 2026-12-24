package slimeknights.mantle.loot;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Registry;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import com.jaymostinkering.neo.bus.IEventBus;
import com.jaymostinkering.neo.common.loot.IGlobalLootModifier;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.jaymostinkering.neo.registries.DeferredHolder;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.loot.condition.BlockTagLootCondition;
import slimeknights.mantle.loot.condition.HasLootContextSetCondition;
import slimeknights.mantle.loot.entry.TagPreferenceLootEntry;
import slimeknights.mantle.loot.function.SetFluidLootFunction;
import slimeknights.mantle.loot.modifier.AddEntryLootModifier;
import slimeknights.mantle.loot.modifier.ReplaceItemLootModifier;
import slimeknights.mantle.loot.modifier.condition.AndLootModifierCondition;
import slimeknights.mantle.loot.modifier.condition.ContainsItemLootModifierCondition;
import slimeknights.mantle.loot.modifier.condition.ContextLootModifierCondition;
import slimeknights.mantle.loot.modifier.condition.EmptyLootModifierCondition;
import slimeknights.mantle.loot.modifier.condition.ILootModifierCondition;
import slimeknights.mantle.loot.modifier.condition.InvertedLootModifierCondition;
import slimeknights.mantle.loot.modifier.condition.OrLootModifierCondition;
import slimeknights.mantle.recipe.condition.TagEmptyCondition;
import slimeknights.mantle.recipe.condition.TagFilledCondition;
import slimeknights.mantle.registration.deferred.LootConditionDeferredRegister;
import slimeknights.mantle.registration.deferred.LootEntryDeferredRegister;
import slimeknights.mantle.registration.deferred.LootFunctionDeferredRegister;


/** Handles any loot table registration */
public class MantleLoot {
  private static final LootConditionDeferredRegister LOOT_CONDITIONS = new LootConditionDeferredRegister(Mantle.modId);
  private static final LootFunctionDeferredRegister LOOT_FUNCTIONS = new LootFunctionDeferredRegister(Mantle.modId);
  private static final LootEntryDeferredRegister LOOT_ENTRIES = new LootEntryDeferredRegister(Mantle.modId);


  private MantleLoot() {}

  /** Registers this to the bus */
  public static void init(IEventBus bus) {
    LOOT_CONDITIONS.register(bus);
    LOOT_FUNCTIONS.register(bus);
    LOOT_ENTRIES.register(bus);
  }

  /** Matches if the passed tag is empty */
  public static final DeferredHolder<MapCodec<? extends LootItemCondition>, ?> TAG_EMPTY = LOOT_CONDITIONS.register("tag_empty", TagEmptyCondition.CODEC);
  /** Matches if the passed tag is filled */
  public static final DeferredHolder<MapCodec<? extends LootItemCondition>, ?> TAG_FILLED = LOOT_CONDITIONS.register("tag_filled", TagFilledCondition.CODEC);
  /** Condition to match a block tag and property predicate */
  public static final DeferredHolder<MapCodec<? extends LootItemCondition>, ?> BLOCK_TAG_CONDITION = LOOT_CONDITIONS.register("block_tag", BlockTagLootCondition.CODEC);
  /** Condition for global loot modifiers that ensures a context set is present. Useful to check if we are in a specific context like entity. */
  public static final DeferredHolder<MapCodec<? extends LootItemCondition>, ?> HAS_CONTEXT_SET = LOOT_CONDITIONS.register("has_context_set", HasLootContextSetCondition.CODEC);

  /** Function to add block entity texture to a dropped item */
  @SuppressWarnings("removal")
  public static final DeferredHolder<MapCodec<? extends LootItemFunction>, ?> RETEXTURED_FUNCTION = LOOT_FUNCTIONS.register("fill_retextured_block", slimeknights.mantle.loot.function.RetexturedLootFunction.CODEC);
  /** Function to add a fluid to an item fluid capability */
  public static final DeferredHolder<MapCodec<? extends LootItemFunction>, ?> SET_FLUID_FUNCTION = LOOT_FUNCTIONS.register("set_fluid", SetFluidLootFunction.CODEC);

  /** Entry to pull a value from a tag preference */
  public static final DeferredHolder<MapCodec<? extends LootPoolEntryContainer>, ?> TAG_PREFERENCE = LOOT_ENTRIES.register("tag_preference", TagPreferenceLootEntry.CODEC);

  /** Registers the global loot modifier codecs and loot modifier conditions */
  public static void registerGlobalLootModifiers() {
    {
      // global loot modifiers
      Registry<MapCodec<? extends IGlobalLootModifier>> registry = NeoForgeRegistries.GLOBAL_LOOT_MODIFIER_SERIALIZERS;
      Registry.register(registry, Mantle.getResource("add_entry"), AddEntryLootModifier.CODEC);
      Registry.register(registry, Mantle.getResource("replace_item"), ReplaceItemLootModifier.CODEC);

      // loot modifier conditions
      ILootModifierCondition.LOADER.register(Mantle.getResource("inverted"), InvertedLootModifierCondition.CODEC);
      ILootModifierCondition.LOADER.register(Mantle.getResource("and"), AndLootModifierCondition.CODEC);
      ILootModifierCondition.LOADER.register(Mantle.getResource("or"), OrLootModifierCondition.CODEC);
      ILootModifierCondition.LOADER.register(Mantle.getResource("context"), ContextLootModifierCondition.CODEC);
      ILootModifierCondition.LOADER.register(Mantle.getResource("contains_item"), ContainsItemLootModifierCondition.CODEC);
      ILootModifierCondition.LOADER.register(Mantle.getResource("empty"), EmptyLootModifierCondition.CODEC);
    }
  }
}
