package slimeknights.tconstruct.library.modifiers.modules.technical;

import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import com.jaymostinkering.neo.attachment.AttachmentType;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.primitive.BooleanLoadable;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.AttachmentTypeLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.armor.EquipmentChangeModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.context.EquipmentChangeContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * Module for keeping track of the total level of a modifier across all pieces of equipment. Does not support incremental, use {@link slimeknights.tconstruct.library.modifiers.modules.behavior.AttributeModule} for that.
 * @see slimeknights.tconstruct.library.modifiers.modules.behavior.AttributeModule
 * @see slimeknights.tconstruct.library.modifiers.modules.behavior.ShowOffhandModule
 * @see AttachmentTypeLoadable#INTEGERS
 */
public record ArmorLevelModule(AttachmentType<Integer> attachment, boolean allowBroken, @Nullable TagKey<Item> heldTag) implements HookProvider, EquipmentChangeModifierHook, ModifierModule {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ArmorLevelModule>defaultHooks(ModifierHooks.EQUIPMENT_CHANGE);
  public static final RecordLoadable<ArmorLevelModule> LOADER = RecordLoadable.create(
    AttachmentTypeLoadable.INTEGERS.requiredField("attachment", ArmorLevelModule::attachment),
    BooleanLoadable.INSTANCE.defaultField("allow_broken", false, ArmorLevelModule::allowBroken),
    Loadables.ITEM_TAG.nullableField("held_tag", ArmorLevelModule::heldTag),
    ArmorLevelModule::new);

  public ArmorLevelModule(Supplier<AttachmentType<Integer>> attachment, boolean allowBroken, @Nullable TagKey<Item> heldTag) {
    this(attachment.get(), allowBroken, heldTag);
  }

  @Override
  public RecordLoadable<ArmorLevelModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void onEquip(ToolStackView tool, ModifierEntry modifier, EquipmentChangeContext context) {
    addLevelsIfArmor(tool, context, attachment, modifier.intEffectiveLevel(), allowBroken, heldTag);
  }

  @Override
  public void onUnequip(ToolStackView tool, ModifierEntry modifier, EquipmentChangeContext context) {
    addLevelsIfArmor(tool, context, attachment, -modifier.intEffectiveLevel(), allowBroken, heldTag);
  }


  /* Helpers */

  /**
   * Adds levels to the given key in entity modifier data for an armor modifier
   * @param context     Equipment change context
   * @param attachment  Attachment to modify
   * @param amount      Amount to add
   */
  public static void addLevels(EquipmentChangeContext context, AttachmentType<Integer> attachment, int amount) {
    LivingEntity entity = context.getEntity();
    int totalLevels = entity.getData(attachment) + amount;
    if (totalLevels <= 0) {
      entity.removeData(attachment);
    } else {
      entity.setData(attachment, totalLevels);
    }
  }

  /** Checks if the given slot is valid */
  public static boolean validSlot(ToolStackView tool, EquipmentSlot slot, @Nullable TagKey<Item> heldTag) {
    return slot.isArmor() || heldTag != null && tool.hasTag(heldTag);
  }

  /**
   * Adds levels to the given key in entity modifier data for an armor modifier
   * @param tool        Tool instance
   * @param context     Equipment change context
   * @param attachment  Attachment to modify
   * @param amount      Amount to add
   * @param heldTag     Tag to check to validate held items, if null held items are considered to never be valid
   */
  public static void addLevelsIfArmor(ToolStackView tool, EquipmentChangeContext context, AttachmentType<Integer> attachment, int amount, boolean allowBroken, @Nullable TagKey<Item> heldTag) {
    if (validSlot(tool, context.getChangedSlot(), heldTag) && (allowBroken || !tool.isBroken())) {
      addLevels(context, attachment, amount);
    }
  }
}
