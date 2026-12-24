package slimeknights.tconstruct.library.modifiers.impl;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.IncrementalModifierEntry;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.modifiers.hook.behavior.ToolDamageModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.display.DurabilityDisplayModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.special.CapacityBarHook;
import slimeknights.tconstruct.library.modifiers.modules.capacity.CapacityBarValidator;
import slimeknights.tconstruct.library.modifiers.modules.capacity.DurabilityShieldModule;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.tools.component.CollectionComponent;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;

/** @deprecated use {@link DurabilityShieldModule} with {@link CapacityBarHook} */
@Deprecated
public abstract class DurabilityShieldModifier extends Modifier implements CapacityBarHook, ToolDamageModifierHook, DurabilityDisplayModifierHook {
  @Override
  protected void registerHooks(Builder hookBuilder) {
    super.registerHooks(hookBuilder);
    hookBuilder.addModule(new CapacityBarValidator(this));
    hookBuilder.addHook(this, ModifierHooks.TOOL_DAMAGE, ModifierHooks.DURABILITY_DISPLAY, ModifierHooks.CAPACITY_BAR);
  }

  @Override
  public Component getDisplayName(ToolStackView tool, ModifierEntry entry, @Nullable RegistryAccess access) {
    return IncrementalModifierEntry.addAmountToName(getDisplayName(entry.getLevel()), getAmount(tool), getCapacity(tool, entry));
  }


  /* Damaging */

  @Override
  public int beforeDamageTool(ToolStackView tool, ModifierEntry modifier, int amount, @Nullable LivingEntity holder, ItemStack stack, ModifierId cause) {
    return DurabilityShieldModule.onDamageTool(this, tool, modifier, amount, 1);
  }

  @Override
  public int getDurabilityWidth(ToolStackView tool, ModifierEntry modifier) {
    int shield = getAmount(tool);
    if (shield > 0) {
      return DurabilityDisplayModifierHook.getWidthFor(shield, getCapacity(tool, modifier));
    }
    return 0;
  }


  /* Helpers */

  /** Gets the key to use for teh shield */
  protected Identifier getShieldKey() {
    return id().id();
  }

  @Override
  public int getAmount(ToolStackView tool) {
    return ResourceMap.get(tool, TinkerData.MODIFIER_CAPACITY).getOrDefault(getShieldKey(), 0);
  }

  @Override
  public void setAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
    Identifier id = getShieldKey();
    if (amount == 0) {
      ResourceMap.remove(tool, TinkerData.MODIFIER_CAPACITY, id);
    } else {
      ResourceMap.put(tool, TinkerData.MODIFIER_CAPACITY, id, amount);
    }
  }

  @Override
  public void addAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
    if (amount != 0) {
      ResourceMap<Integer> map = ResourceMap.get(tool, TinkerData.MODIFIER_CAPACITY);
      Identifier id = getShieldKey();
      int newAmount = amount + map.getOrDefault(id, 0);
      if (newAmount == 0) {
        CollectionComponent.set(tool, TinkerData.MODIFIER_CAPACITY, map.without(id));
      } else {
        tool.set(TinkerData.MODIFIER_CAPACITY, map.with(id, newAmount));
      }
    }
  }
}
