package slimeknights.tconstruct.library.modifiers.hook.build;

import net.minecraft.core.component.DataComponentType;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import java.util.Collection;

/**
 * Hook for adding and removing data components on a tool that are not {@link ToolStack#isRestricted(DataComponentType)}. Used when mods rely on components for their API rather than something nice like {@link com.jaymostinkering.neo.common.ItemAbilities}.
 * <p>
 * It is generally better to use {@link VolatileDataModifierHook} when possible, or persistent data if you need it preserved between rebuilds.
 * However, since registering another mod's component as volatile may break addons that use it in {@link slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableVariant} that is not always viable.
 * <p>
 * Any components added using this hook will not be automatically removed if your modifier is removed. You must also use {@link ModifierRemovalHook} to remove the data.
 */
public interface RawDataModifierHook {
  /**
   * Allows editing a restricted view of the tools raw NBT. You are responsible for cleaning up that data on removal via {@link ModifierRemovalHook#onRemoved(ToolStackView, ModifierHolder)}.
   * This may be called when your data is already on the tool, ensure running multiple times in a row will give the same result.
   * In most cases volatile data via {@link VolatileDataModifierHook} is a much better choice, only use this hook if you have no other choice.
   * <br>
   * Alternatives:
   * <ul>
   *   <li>{@link VolatileDataModifierHook}: Modifier data that automatically cleans up when the modifier is removed.</li>
   * </ul>
   * @param tool     Tool stack instance. Can modify data using {@link ToolStackView#set(DataComponentType, Object)} provided it's not {@link ToolStack#isRestricted(DataComponentType)}.
   * @param modifier Modifier entry of the modifier
   */
  void addRawData(ToolStackView tool, ModifierEntry modifier);

  /** Merger that runs all hooks */
  record AllMerger(Collection<RawDataModifierHook> modules) implements RawDataModifierHook {
    @Override
    public void addRawData(ToolStackView tool, ModifierEntry modifier) {
      for (RawDataModifierHook module : modules) {
        module.addRawData(tool, modifier);
      }
    }
  }
}
