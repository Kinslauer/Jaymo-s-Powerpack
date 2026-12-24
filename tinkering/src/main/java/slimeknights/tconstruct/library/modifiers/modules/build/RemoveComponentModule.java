package slimeknights.tconstruct.library.modifiers.modules.build;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ModifierRemovalHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Module that removes a data component when the given modifier is removed.
 * Designed to be used alongside {@link slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableDataComponent} for recipes adding persistent data.
 * Components may only be used in this module if they are not {@link slimeknights.tconstruct.library.tools.stack.ToolStack#isDisallowed(DataComponentType)}.
 */
public record RemoveComponentModule(DataComponentType<?> component) implements ModifierModule, ModifierRemovalHook {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<RemoveComponentModule>defaultHooks(ModifierHooks.REMOVE);
  public static final RecordLoadable<RemoveComponentModule> LOADER = RecordLoadable.create(TinkerLoadables.ALLOWED_COMPONENT.requiredField("component", RemoveComponentModule::component), RemoveComponentModule::new);

  @Override
  public RecordLoadable<RemoveComponentModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    tool.remove(component);
    return null;
  }
}
