package slimeknights.tconstruct.library.modifiers.modules.display;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import slimeknights.mantle.client.ResourceColorManager;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.ModifierHooks;
import slimeknights.tconstruct.library.modifiers.hook.display.DisplayNameModifierHook;
import slimeknights.tconstruct.library.modifiers.modules.ModifierModule;
import slimeknights.tconstruct.library.module.HookProvider;
import slimeknights.tconstruct.library.module.ModuleHook;
import slimeknights.tconstruct.library.tools.component.ResourceMap;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Supplier;

/**
 * Module that colors the display name based on the variant.
 * @param component  Component to fetch from the tool. Needs to be either {@link ResourceMap} or have a reasonable {@link Object#toString()}.
 * @see ModifierVariantNameModule
 * @see MaterialVariantColorModule
 */
public record ModifierVariantColorModule(DataComponentType<?> component) implements ModifierModule, DisplayNameModifierHook {
  public static final RecordLoadable<ModifierVariantColorModule> LOADER = RecordLoadable.create(Loadables.DATA_COMPONENT_TYPE.requiredField("component", ModifierVariantColorModule::component), ModifierVariantColorModule::new);
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<ModifierVariantColorModule>defaultHooks(ModifierHooks.DISPLAY_NAME);

  public ModifierVariantColorModule(Supplier<? extends DataComponentType<?>> component) {
    this(component.get());
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public RecordLoadable<ModifierVariantColorModule> getLoader() {
    return LOADER;
  }

  @Override
  public Component getDisplayName(ToolStackView tool, ModifierEntry entry, Component name, @Nullable RegistryAccess access) {
    Object variant = tool.get(component);
    if (variant instanceof ResourceMap<?> map) {
      variant = map.get(entry.id());
    }
    if (variant != null) {
      TextColor color = ResourceColorManager.getOrNull(entry.getModifier().getTranslationKey() + '.' + variant);
      if (color != null) {
        return name.copy().withStyle(name.getStyle().withColor(color));
      }
    }
    return name;
  }
}
