package slimeknights.tconstruct.tools.modules.cosmetic;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.library.TinkerData;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Creates a new trim module */
@RequiredArgsConstructor
public class TrimModule implements ModifierModule, DisplayNameModifierHook, ModifierRemovalHook, TrimComponentHook {
  private static final String FORMAT_KEY = TConstruct.makeTranslationKey("modifier", "trim.formatted");
  private static final List<ModuleHook<?>> DEFAULT_HOOKS = HookProvider.<TrimModule>defaultHooks(ModifierHooks.DISPLAY_NAME, ModifierHooks.REMOVE, ModifierHooks.TRIM_COMPONENT);
  public static final RecordLoadable<TrimModule> LOADER = RecordLoadable.create(TrimComponentHook.TRIM_COMPONENT.requiredField("component", TrimModule::getTrimComponent), TrimModule::new);

  /** Component to fetch the trim */
  @Getter
  private final DataComponentType<ArmorTrim> trimComponent;
  /** Cache of styles for each material. */
  private final Map<ArmorTrim,Component> formattedCache = new HashMap<>();

  @Override
  public RecordLoadable<TrimModule> getLoader() {
    return LOADER;
  }

  @Override
  public List<ModuleHook<?>> getDefaultHooks() {
    return DEFAULT_HOOKS;
  }

  @Override
  public Component getDisplayName(ToolStackView tool, ModifierEntry entry, Component name, @Nullable RegistryAccess access) {
    ArmorTrim trim = tool.get(trimComponent);
    // if no trim, return original name
    if (trim == null) {
      return name;
    }
    Component formatted = formattedCache.get(trim);
    if (formatted == null) {
      if (access == null) {
        return name;
      }
      TrimMaterial material = trim.material().value();
      // if requested, ignore the pattern in the tooltip. Used by the recipe for display items
      Component patternComponent = tool.has(TinkerData.HIDE_TRIM_PATTERN) ? Component.translatable(entry.getModifier().getTranslationKey()) : trim.pattern().value().description();
      // format is "___ Armor Trim (___ Material)"
      formatted = Component.translatable(FORMAT_KEY, patternComponent, material.description()).withStyle(material.description().getStyle());
      formattedCache.put(trim, formatted);
    }
    return formatted;
  }

  @Nullable
  @Override
  public Component onRemoved(ToolStackView tool, ModifierHolder modifier) {
    tool.remove(trimComponent);
    return null;
  }
}
