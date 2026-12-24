package slimeknights.tconstruct.library.modifiers.modules.technical;

import slimeknights.tconstruct.library.tools.context.EquipmentContext;
import lombok.Getter;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlot.Type;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.armor.EquipmentChangeModifierHook;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.context.EquipmentChangeContext;
import slimeknights.tconstruct.library.tools.definition.ModifiableArmorMaterial;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.logic.InteractionHandler;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Function;

/** Module for keeping track of a single slot to run all logic for the modifier */
public record SlotInChargeModule(Identifier key, @Nullable TagKey<Item> heldTag) implements HookProvider, EquipmentChangeModifierHook {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<SlotInChargeModule>defaultHooks(ModifierHooks.EQUIPMENT_CHANGE);
  private static final Function<Identifier, SlotInCharge> CONSTRUCTOR = key -> new SlotInCharge();

  public SlotInChargeModule(Identifier key) {
    this(key, TinkerTags.Items.HELD);
  }

  /** Checks if the given tool cares about this modifier */
  private boolean toolValid(ToolStackView tool, EquipmentSlot slot, EquipmentChangeContext context) {
    return !tool.isBroken() && !context.getEntity().level().isClientSide() && ArmorLevelModule.validSlot(tool, slot, heldTag);
  }

  @Override
  public void onUnequip(ToolStackView tool, ModifierEntry modifier, EquipmentChangeContext context) {
    // remove slot in charge if that is us
    EquipmentSlot slot = context.getChangedSlot();
    if (toolValid(tool, slot, context)) {
      SlotInCharge slotInCharge = context.getEntity().getData(TinkerData.SLOT_IN_CHARGE).get(key);
      if (slotInCharge != null) {
        slotInCharge.removeSlot(slot);
      }
    }
  }

  @Override
  public void onEquip(ToolStackView tool, ModifierEntry modifier, EquipmentChangeContext context) {
    EquipmentSlot slot = context.getChangedSlot();
    if (toolValid(tool, slot, context)) {
      context.getEntity().getData(TinkerData.SLOT_IN_CHARGE).computeIfAbsent(key, CONSTRUCTOR).addSlot(slot, modifier.getLevel());
    }
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  /** Checks if the given slot is in charge */
  public static boolean isInCharge(LivingEntity entity, Identifier key, EquipmentSlot slot) {
    SlotInCharge inCharge = entity.getData(TinkerData.SLOT_IN_CHARGE).get(key);
    return inCharge != null && inCharge.inCharge == slot;
  }

  /** Gets the total level if the passed slot is in charge. */
  public static int getLevel(LivingEntity entity, Identifier key, EquipmentSlot slot) {
    SlotInCharge inCharge = entity.getData(TinkerData.SLOT_IN_CHARGE).get(key);
    return inCharge != null && inCharge.inCharge == slot ? inCharge.totalLevel : 0;
  }

  /** Tracker to determine which slot should be in charge */
  public static class SlotInCharge {
    private final int[] levels = new int[EquipmentContext.SLOTS];
    @Getter
    private int totalLevel = 0;
    @Getter
    @Nullable
    private EquipmentSlot inCharge = null;

    private SlotInCharge() {}

    /** Adds the given slot to the tracker */
    private void addSlot(EquipmentSlot slotType, int level) {
      int index = slotType.getId();
      totalLevel += level - levels[index];
      levels[index] = level;
      // prefer armor in charge as hand only runs when blocking, prefer mainhand over offhand
      if (inCharge == null || (inCharge.getType() == Type.HAND && slotType != EquipmentSlot.OFFHAND)) {
        inCharge = slotType;
      }
    }

    /** Removes the given slot from the tracker */
    private void removeSlot(EquipmentSlot slotType) {
      int index = slotType.getId();
      totalLevel -= levels[index];
      levels[index] = 0;
      // prioritize armor slots
      for (EquipmentSlot armorSlot : ModifiableArmorMaterial.ARMOR_SLOTS) {
        if (levels[armorSlot.getId()] > 0) {
          inCharge = armorSlot;
          return;
        }
      }
      // if none, find a hand slot
      for (EquipmentSlot hand : InteractionHandler.HAND_SLOTS) {
        if (levels[hand.getId()] > 0) {
          inCharge = hand;
          return;
        }
      }
      inCharge = null;
    }
  }
}
