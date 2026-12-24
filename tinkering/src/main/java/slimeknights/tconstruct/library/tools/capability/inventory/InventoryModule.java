package slimeknights.tconstruct.library.tools.capability.inventory;

import com.jaymostinkering.neo.items.ContainerContents;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntStack;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import com.jaymostinkering.neo.common.MutableDataComponentHolder;
import slimeknights.mantle.data.loadable.field.LoadableField;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.item.ItemPredicate;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.json.IntRange;
import slimeknights.tconstruct.library.json.LevelingInt;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ModifierRemovalHook;
import slimeknights.tconstruct.library.modifiers.hook.build.ValidateModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.build.VolatileDataModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.SlotStackModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModuleBuilder;
import slimeknights.tconstruct.library.modifiers.util.ModuleWithKey;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.tools.capability.inventory.ToolInventoryCapability.InventoryModifierHook;
import slimeknights.tconstruct.library.tools.capability.inventory.ToolInventoryCapability.StackMatch;
import slimeknights.tconstruct.library.tools.component.CollectionComponent;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.ToolContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.library.tools.stack.VolatileBuilder;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Predicate;

@Getter
@Accessors(fluent = true)
@RequiredArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryModule implements ModifierModule, InventoryModifierHook, VolatileDataModifierHook, ValidateModifierHook, ModifierRemovalHook, ModuleWithKey, ConditionalModule<ToolContext>, SlotStackModifierHook {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<InventoryModule>defaultHooks(ToolInventoryCapability.HOOK, ModifierHooks.VOLATILE_DATA, ModifierHooks.VALIDATE, ModifierHooks.REMOVE, ModifierHooks.SLOT_STACK);
  /** Error for if the container has items preventing modifier removal */
  private static final Component HAS_ITEMS = TConstruct.makeTranslation("modifier", "inventory_cannot_remove");
  // fields
  protected static final LoadableField<LevelingInt, InventoryModule> SLOTS_FIELD = LevelingInt.LOADABLE.requiredField("slots", InventoryModule::slots);
  protected static final LoadableField<LevelingInt, InventoryModule> LIMIT_FIELD = LevelingInt.LOADABLE.defaultField("limit", LevelingInt.flat(64), InventoryModule::slotLimit);
  protected static final LoadableField<IJsonPredicate<Item>, InventoryModule> FILTER_FIELD = ItemPredicate.LOADER.defaultField("filter", InventoryModule::filter);
  protected static final LoadableField<Pattern, InventoryModule> PATTERN_FIELD = Pattern.LOADABLE.nullableField("pattern", InventoryModule::pattern);
  protected static final LoadableField<IntRange,InventoryModule> VALIDATION_FIELD = ModifierEntry.VALID_LEVEL.defaultField("validation_level", InventoryModule::validationLevel);
  /** Loader instance */
  public static final RecordLoadable<InventoryModule> LOADER = RecordLoadable.create(KEY_FIELD, SLOTS_FIELD, LIMIT_FIELD, FILTER_FIELD, PATTERN_FIELD, ModifierCondition.CONTEXT_FIELD, VALIDATION_FIELD, InventoryModule::new);

  /** Module adding an inventory to a tool */
  private final @Nullable Identifier key;
  /** Location to save the inventory */
  private final LevelingInt slots;
  /** Slots to add to the tool */
  private final LevelingInt slotLimit;
  /** Maximum stack size in each slot */
  private final IJsonPredicate<Item> filter;
  /** Filter for valid items in the slot */
  private final @Nullable Pattern pattern;
  /** Slot background to show */
  private final ModifierCondition<ToolContext> condition;
  /** Additional conditions */
  private final IntRange validationLevel;

  @Override
  public RecordLoadable<? extends InventoryModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }


  /* Properties */

  /** Gets the number of slots at the given level, assuming this module is active */
  private int getPotentialSlots(float level) {
    return Math.max(0, slots.computeForLevel(level));
  }

  @Override
  public int getSlots(ToolStackView tool, ModifierEntry modifier) {
    return condition.matches(tool, modifier) ? getPotentialSlots(modifier.getEffectiveLevel()) : 0;
  }

  @Override
  public void addVolatileData(ToolContext context, ModifierEntry modifier, VolatileBuilder builder, MutableDataComponentHolder volatileData) {
    if (condition.matches(context, modifier)) {
      ToolInventoryCapability.addSlots(builder, getPotentialSlots(modifier.getEffectiveLevel()));
    }
  }

  @Override
  public int getSlotLimit(ToolStackView tool, ModifierEntry modifier, int slot) {
    return slotLimit.compute(modifier.getEffectiveLevel());
  }

  @Override
  public boolean isItemValid(ToolStackView tool, ModifierEntry modifier, int slot, ItemStack stack) {
    return condition.matches(tool, modifier) && filter.matches(stack.getItem());
  }

  @Nullable
  @Override
  public Pattern getPattern(ToolStackView tool, ModifierEntry modifier, int slot, boolean hasStack) {
    return hasStack ? null : pattern;
  }


  /* Inventory */

  /** Gets the current contents object from the tool */
  private ItemContainerContents getContents(DataComponentHolder tool, ModifierEntry modifier) {
    return ResourceMap.get(tool, TinkerData.MODIFIER_INVENTORY).getOrDefault(getKey(modifier), ItemContainerContents.EMPTY);
  }

  /** Gets the item in the given contents, returning {@link ItemStack#EMPTY} if the index is invalid. */
  public static ItemStack getStackFromContents(ItemContainerContents contents, int slot) {
    if (slot < contents.size()) {
      return ContainerContents.get(contents, slot);
    }
    return ItemStack.EMPTY;
  }

  @Override
  public ItemStack getStack(ToolStackView tool, ModifierEntry modifier, int slot) {
    if (slot >= 0 && slot < getSlots(tool, modifier)) {
      return getStackFromContents(getContents(tool, modifier), slot);
    }
    return ItemStack.EMPTY;
  }

  @Override
  public void setStack(ToolStackView tool, ModifierEntry modifier, int slot, ItemStack stack) {
    int slots = getSlots(tool, modifier);
    if (slot >= 0 && slot < slots) {
      // fetch current inventory
      ResourceMap<ItemContainerContents> map = ResourceMap.get(tool, TinkerData.MODIFIER_INVENTORY);
      Identifier key = getKey(modifier);
      ItemContainerContents contents = map.getOrDefault(key, ItemContainerContents.EMPTY);

      // if the stack is unchanged, take no action. This notably also compares size
      if (!ItemStack.matches(stack, getStackFromContents(contents, slot))) {
        // ensure we have space for all desired stacks and all existing stacks
        NonNullList<ItemStack> list = NonNullList.withSize(Math.max(slots, contents.size()), ItemStack.EMPTY);
        contents.copyInto(list);
        list.set(slot, stack);
        tool.set(TinkerData.MODIFIER_INVENTORY, map.withForced(key, ItemContainerContents.fromItems(list)));
      }
    }
  }


  /* Validation */

  @Nullable
  @Override
  public Component validate(ToolStackView tool, ModifierEntry modifier) {
    // don't validate if the module is not running
    if (condition.tool().matches(tool) && validationLevel.test(modifier.getLevel())) {
      ResourceMap<ItemContainerContents> map = ResourceMap.get(tool, TinkerData.MODIFIER_INVENTORY);
      Identifier key = getKey(modifier);
      ItemContainerContents contents = map.getOrDefault(key, ItemContainerContents.EMPTY);

      // if new size is less than current size, need to do something
      int maxSlots = getSlots(tool, modifier);
      int currentSlots = contents.size();
      if (currentSlots > maxSlots) {
        // new size of 0 means we want nothing. No need to recreate, just clear it out
        if (maxSlots == 0) {
          for (int i = 0; i < currentSlots; i++) {
            if (!ContainerContents.get(contents, i).isEmpty()) {
              return HAS_ITEMS;
            }
          }
          // nothing found? we can clear the map
          CollectionComponent.set(tool, TinkerData.MODIFIER_INVENTORY, map.without(key));
        } else {
          // start building the new list
          NonNullList<ItemStack> list = NonNullList.withSize(maxSlots, ItemStack.EMPTY);
          // will be decreasing the inventory size, find all available space for any slots that would be removed
          IntStack freeSlots = new IntArrayList(maxSlots);
          // loop in reverse order so that slots get inserted into earlier positions first
          // functionally same as just using a queue, but slightly more optimal
          for (int i = maxSlots - 1; i >= 0; i--) {
            ItemStack stack = ContainerContents.get(contents, i);
            if (stack.isEmpty()) {
              freeSlots.push(i);
            } else {
              list.set(i, stack);
            }
          }
          // loop over overflow, placing it in the first available free slot
          for (int i = maxSlots; i < currentSlots; i++) {
            ItemStack stack = ContainerContents.get(contents, i);
            if (!stack.isEmpty()) {
              // no free slots remaining? error
              if (freeSlots.isEmpty()) {
                return HAS_ITEMS;
              }
              list.set(freeSlots.popInt(), stack);
            }
          }
          // update data on the tool
          tool.set(TinkerData.MODIFIER_INVENTORY, map.withForced(key, ItemContainerContents.fromItems(list)));
        }
      }
    }
    return null;
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    // if we currently have any items, then return an error
    Identifier key = getKey(modifier);
    ResourceMap<ItemContainerContents> map = ResourceMap.get(tool, TinkerData.MODIFIER_INVENTORY);
    ItemContainerContents contents = map.getOrDefault(key, ItemContainerContents.EMPTY);
    for (int i = 0; i < contents.size(); i++) {
      if (!ContainerContents.get(contents, i).isEmpty()) {
        return HAS_ITEMS;
      }
    }
    // remove the map now that we know its empty
    CollectionComponent.set(tool, TinkerData.MODIFIER_INVENTORY, map.without(key));
    return null;
  }


  /* Helpers */

  @Override
  public StackMatch findStack(ToolStackView tool, ModifierEntry modifier, Predicate<ItemStack> predicate) {
    // can save a lot of effort if we have no slots
    int slots = getSlots(tool, modifier);
    if (slots > 0) {
      ItemContainerContents contents = getContents(tool, modifier);
      // ensure we don't read out of bounds
      int max = Math.min(slots, contents.size());
      for (int i = 0; i < max; i++) {
        ItemStack stack = ContainerContents.get(contents, i);
        if (!stack.isEmpty() && predicate.test(stack)) {
          return new StackMatch(stack, slots);
        }
      }
    }
    return StackMatch.EMPTY;
  }

  @Override
  public List<ItemStack> getAllStacks(ToolStackView tool, ModifierEntry entry, List<ItemStack> stackList) {
    // can save effort if we have no slots
    int slots = getSlots(tool, entry);
    if (slots > 0) {
      ItemContainerContents contents = getContents(tool, entry);
      int max = Math.min(slots, contents.size());
      for (int i = 0; i < max; i++) {
        ItemStack stack = ContainerContents.get(contents, i);
        if (!stack.isEmpty()) {
          stackList.add(stack);
        }
      }
    }
    return stackList;
  }


  /* Slot interaction */

  @Override
  public boolean overrideOtherStackedOnMe(ToolStackView slotTool, ModifierEntry modifier, ItemStack held, Slot slot, Player player, SlotAccess access) {
    if (getSlots(slotTool, modifier) > 0) {
      return InventorySlotMenuModule.INSTANCE.overrideOtherStackedOnMe(slotTool, modifier, held, slot, player, access);
    }
    return false;
  }

  /* Builder */

  /** Creates a new builder instance */
  public static Builder builder() {
    return new Builder();
  }

  @Accessors(fluent = true)
  @Setter
  public static class Builder extends ModuleBuilder.Context<Builder> implements ModuleWithKey.Builder<Builder> {
    @Nullable
    protected Identifier key = null;
    protected LevelingInt slotLimit = LevelingInt.flat(64);
    protected IJsonPredicate<Item> filter = ItemPredicate.ANY;
    @Nullable
    protected Pattern pattern = null;
    protected IntRange validationLevel = ModifierEntry.VALID_LEVEL;

    protected Builder() {}

    /** Copies properties from the given module, excluding slots which is terminal. */
    public Builder from(InventoryModule inventory) {
      this.key = inventory.key;
      this.slotLimit = inventory.slotLimit;
      this.filter = inventory.filter;
      this.pattern = inventory.pattern;
      this.validationLevel = inventory.validationLevel;
      this.condition = inventory.condition;
      return this;
    }

    /** Sets the base slot limit */
    public Builder flatLimit(int limit) {
      return slotLimit(LevelingInt.flat(limit));
    }

    /** Sets the base slot limit */
    public Builder limitPerLevel(int limit) {
      return slotLimit(LevelingInt.eachLevel(limit));
    }

    /** Builds the final instance */
    public InventoryModule slots(LevelingInt slots) {
      return new InventoryModule(key, slots, slotLimit, filter, pattern, condition, validationLevel);
    }

    /** Builds the final instance */
    public InventoryModule slots(int base, int perLevel) {
      return slots(new LevelingInt(base, perLevel));
    }

    /** Builds the final instance */
    public InventoryModule flatSlots(int slots) {
      return slots(slots, 0);
    }

    /** Builds the final instance */
    public InventoryModule slotsPerLevel(int slots) {
      return slots(0, slots);
    }
  }
}
