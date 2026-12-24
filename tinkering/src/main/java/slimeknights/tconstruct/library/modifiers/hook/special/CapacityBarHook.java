package slimeknights.tconstruct.library.modifiers.hook.special;

import lombok.RequiredArgsConstructor;
import net.minecraft.resources.Identifier;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.modules.capacity.CapacityBarValidator;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.module.ModuleHookMap.Builder;
import slimeknights.tconstruct.library.tools.component.CollectionComponent;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.List;

/** Hook for a capacity bar on a tool, typically used for durability. */
public interface CapacityBarHook {
  /** Gets the current amount. */
  int getAmount(ToolStackView tool);

  /** Gets the capacity for the given tool and modifier entry. */
  int getCapacity(ToolStackView tool, ModifierEntry entry);

  /** Sets the amount on the tool. Note that {@code entry} may be {@link ModifierEntry#EMPTY} indicating removal. */
  void setAmount(ToolStackView tool, ModifierEntry entry, int amount);

  /** Adds the given amount to the current shield. */
  default void addAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
    if (amount != 0) {
      setAmount(tool, modifier, getAmount(tool) + amount);
    }
  }

  /** Adds the given amount to the current shield. */
  default void removeAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
    if (amount != 0) {
      setAmount(tool, modifier, getAmount(tool) - amount);
    }
  }

  /** Capacity bar implementation storing data in persistent data */
  @RequiredArgsConstructor
  abstract class ModifierKey implements CapacityBarHook, HookProvider {
    private static final List<ModuleHook<?>> HOOKS = HookProvider.<ModifierKey>defaultHooks(ModifierHooks.CAPACITY_BAR);
    protected final Identifier key;

    @Override
    public List<ModuleHook<?>> getDefaultHooks() {
      return HOOKS;
    }

    @Override
    public void addModules(Builder builder) {
      builder.addModule(new CapacityBarValidator(this));
    }

    @Override
    public int getAmount(ToolStackView tool) {
      return ResourceMap.get(tool, TinkerData.MODIFIER_CAPACITY).getOrDefault(key, 0);
    }

    @Override
    public void setAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
      if (amount == 0) {
        ResourceMap.remove(tool, TinkerData.MODIFIER_CAPACITY, key);
      } else {
        ResourceMap.put(tool, TinkerData.MODIFIER_CAPACITY, key, amount);
      }
    }

    @Override
    public void addAmount(ToolStackView tool, ModifierEntry modifier, int amount) {
      if (amount != 0) {
        ResourceMap<Integer> map = ResourceMap.get(tool, TinkerData.MODIFIER_CAPACITY);
        int newAmount = amount + map.getOrDefault(key, 0);
        if (newAmount == 0) {
          CollectionComponent.set(tool, TinkerData.MODIFIER_CAPACITY, map.without(key));
        } else {
          tool.set(TinkerData.MODIFIER_CAPACITY, map.with(key, newAmount));
        }
      }
    }
  }
}
