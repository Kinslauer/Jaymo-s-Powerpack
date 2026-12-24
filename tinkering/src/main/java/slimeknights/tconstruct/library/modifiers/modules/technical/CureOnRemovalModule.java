package slimeknights.tconstruct.library.modifiers.modules.technical;

import com.jaymostinkering.neo.common.EffectCure;
import com.jaymostinkering.neo.common.EffectCures;
import lombok.RequiredArgsConstructor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.armor.EquipmentChangeModifierHook;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.context.EquipmentChangeContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/** Hook to cure effects using the worn item when its unequipped. Not enabled for composable simply because there is no benefit in JSON even if serialization is trivial. */
@RequiredArgsConstructor
public enum CureOnRemovalModule implements HookProvider, EquipmentChangeModifierHook {
  HELMET(EquipmentSlot.HEAD, "remove_helmet"),
  CHESTPLATE(EquipmentSlot.CHEST, "remove_chestplate"),
  LEGGINGS(EquipmentSlot.LEGS, "remove_leggings"),
  BOOT(EquipmentSlot.FEET, "remove_boots");

  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<CureOnRemovalModule>defaultHooks(ModifierHooks.EQUIPMENT_CHANGE);

  private final EquipmentSlot slot;
  /** Name of the cure that taking this piece off gives, effects meant to end with the piece list it */
  private final String cureName;

  /** Cure that taking this piece off gives */
  public EffectCure cure() {
    return EffectCure.get(cureName);
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public void onUnequip(ToolStackView tool, ModifierEntry modifier, EquipmentChangeContext context) {
    if (context.getChangedSlot() == slot) {
      ToolStackView replacement = context.getReplacementTool();
      if (replacement == null || replacement.getModifierLevel(modifier.getModifier()) == 0 || replacement.getItem() != tool.getItem()) {
        // cure effects tied to wearing the piece
        EffectCures.cure(context.getEntity(), cure());
      }
    }
  }
}
