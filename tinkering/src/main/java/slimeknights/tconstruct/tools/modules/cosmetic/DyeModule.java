package slimeknights.tconstruct.tools.modules.cosmetic;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.Modifier;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.build.ModifierRemovalHook;
import slimeknights.tconstruct.library.modifiers.hook.display.DisplayNameModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;

/** Module implementing {@link slimeknights.tconstruct.tools.TinkerModifiers#dyed} */
public record DyeModule(DataComponentType<TextColor> dyeComponent) implements ModifierModule, DisplayNameModifierHook, ModifierRemovalHook, DyeComponentHook {
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<DyeModule>defaultHooks(ModifierHooks.DISPLAY_NAME, ModifierHooks.REMOVE);
  public static final RecordLoadable<DyeModule> LOADER = RecordLoadable.create(DYE_COMPONENT.requiredField("component", DyeModule::dyeComponent), DyeModule::new);

  @Override
  public RecordLoadable<? extends ModifierModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public Component getDisplayName(ToolStackView tool, ModifierEntry entry, Component name, @Nullable RegistryAccess access) {
    TextColor color = tool.get(dyeComponent);
    if (color != null) {
      Modifier modifier = entry.getModifier();
      return modifier.applyStyle(Component.translatable(modifier.getTranslationKey() + ".formatted",
        Component.literal(String.format("#%06X", color.getValue())).withStyle(Style.EMPTY.withColor(color))
      ));
    }
    return name;
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    tool.remove(dyeComponent);
    return null;
  }
}
