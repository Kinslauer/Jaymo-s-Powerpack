package slimeknights.tconstruct.library.modifiers.modules.build;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.TinkerLoadables;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ModifierRemovalHook;
import slimeknights.tconstruct.library.modifiers.hook.build.RawDataModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition;
import slimeknights.tconstruct.library.modifiers.modules.util.ModifierCondition.ConditionalModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolContext;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Module that adds data to the tool using {@link RawDataModifierHook} for adding non-volatile data to the tool via a modifier.
 * Using this module over {@link VolatileDataModule} ensures it will not conflict if the components is also used in a {@link slimeknights.tconstruct.library.recipe.modifiers.adding.variant.SwappableDataComponent}.
 * Components may only be used in this module if they are not {@link slimeknights.tconstruct.library.tools.stack.ToolStack#isDisallowed(DataComponentType)}.
 * @see VolatileDataModule
 */
public record RawDataModule(DataComponentPatch components, ModifierCondition<ToolContext> condition) implements RawDataModifierHook, ModifierRemovalHook, ModifierModule, ConditionalModule<ToolContext> {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<RawDataModule>defaultHooks(ModifierHooks.RAW_DATA, ModifierHooks.REMOVE);
  public static final RecordLoadable<RawDataModule> LOADER = RecordLoadable.create(TinkerLoadables.ALLOWED_COMPONENTS.requiredField("components", RawDataModule::components), ModifierCondition.CONTEXT_FIELD, RawDataModule::new);

  public RawDataModule(DataComponentPatch components) {
    this(components, ModifierCondition.ANY_CONTEXT);
  }

  /** Creates an instance for a single component. Use {@link DataComponentPatch#builder()} if working with multiple. */
  public static <T> RawDataModule single(DataComponentType<T> type, T value) {
    return new RawDataModule(DataComponentPatch.builder().set(type, value).build());
  }

  /** Creates an instance for a single component. Use {@link DataComponentPatch#builder()} if working with multiple. */
  public static <T> RawDataModule single(Supplier<? extends DataComponentType<T>> type, T value) {
    return single(type.get(), value);
  }

  /** Removes all components added by this module from the tool */
  private void removeComponents(ToolStackView tool) {
    DataComponentPatch.SplitResult split = components.split();
    for (DataComponentType<?> type : split.added().keySet()) {
      tool.remove(type);
    }
    for (DataComponentType<?> type : split.removed()) {
      tool.remove(type);
    }
  }

  @Override
  public void addRawData(ToolStackView tool, ModifierEntry modifier) {
    if (condition.matches(tool, modifier)) {
      tool.applyComponents(components);
    } else {
      // remove components if the condition isn't currently true
      // TODO: if another modifier also adds this component this currently conflicts. Is there a way to remove pre-modifier change that works with material traits?
      removeComponents(tool);
    }
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    // remove regardless of condition, it might be false because of other removed modifiers
    removeComponents(tool);
    return null;
  }

  @Override
  public RecordLoadable<RawDataModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }
}
