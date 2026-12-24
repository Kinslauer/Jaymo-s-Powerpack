package slimeknights.tconstruct.tools.modules.ranged.bow;

import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.mantle.data.predicate.IJsonPredicate;
import slimeknights.mantle.data.predicate.item.ItemPredicate;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.json.IntRange;
import slimeknights.tconstruct.library.json.LevelingInt;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.tools.capability.inventory.InventoryModule;
import slimeknights.tconstruct.library.tools.item.ranged.ModifiableBowItem;
import slimeknights.tconstruct.library.tools.stack.ToolContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;

/** Extension of {@link InventoryModule} with a filter setup for bows. */
public class QuiverInventoryModule extends InventoryModule {
  /** Loader instance */
  public static final RecordLoadable<QuiverInventoryModule> LOADER = RecordLoadable.create(KEY_FIELD, SLOTS_FIELD, LIMIT_FIELD, PATTERN_FIELD, ModifierCondition.CONTEXT_FIELD, VALIDATION_FIELD, QuiverInventoryModule::new);

  private QuiverInventoryModule(@Nullable Identifier key, LevelingInt slots, LevelingInt slotLimit, @Nullable Pattern pattern, ModifierCondition<ToolContext> condition, IntRange validationLevel) {
    super(key, slots, slotLimit, ItemPredicate.ANY, pattern, condition, validationLevel);
  }

  @Override
  public RecordLoadable<QuiverInventoryModule> getLoader() {
    return LOADER;
  }

  @Override
  public boolean isItemValid(ToolStackView tool, ModifierEntry modifier, int slot, ItemStack stack) {
    if (condition().matches(tool, modifier)) {
      return stack.is(ItemTags.ARROWS)
        || tool.hasTag(TinkerTags.Items.CROSSBOWS) && stack.is(Items.FIREWORK_ROCKET)
        || stack.is(TinkerTags.Items.BALLISTA_AMMO) && ModifiableBowItem.isBallista(tool);
    }
    return false;
  }


  /* Builder */

  /** Creates a new builder instance */
  public static Builder builder() {
    return new Builder();
  }

  public static class Builder extends InventoryModule.Builder {
    private Builder() {}

    /** @deprecated Cannot set filter, as the point of the quiver inventory is dynamic filter. */
    @Deprecated
    @Override
    public InventoryModule.Builder filter(IJsonPredicate<Item> filter) {
      return this;
    }

    @Override
    public InventoryModule slots(int base, int perLevel) {
      return new QuiverInventoryModule(key, new LevelingInt(base, perLevel), slotLimit, pattern, condition, validationLevel);
    }
  }
}
