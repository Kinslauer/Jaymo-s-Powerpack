package slimeknights.tconstruct.library.recipe.modifiers.adding.variant;

import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import slimeknights.mantle.data.loadable.Loadables;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;
import slimeknights.tconstruct.library.tools.component.ResourceMap;

import javax.annotation.Nullable;

/**
 * Formats using a component as the argument into the modifier format key.
 * @param component  Component to fetch. Must be {@link slimeknights.tconstruct.library.tools.component.ResourceMap} or have a reasonable {@link Object#toString()} to display.
 */
public record ArgumentVariantFormatter(DataComponentType<?> component) implements VariantFormatter {
  public static final RecordLoadable<ArgumentVariantFormatter> LOADER = RecordLoadable.create(Loadables.DATA_COMPONENT_TYPE.requiredField("component", ArgumentVariantFormatter::component), ArgumentVariantFormatter::new);

  @Nullable
  @Override
  public Component format(DataComponentHolder tool, ModifierHolder modifier) {
    Object value = tool.get(component);
    // if a map, fetch the value for this modifier
    if (value instanceof ResourceMap<?> map) {
      value = map.get(modifier.id());
    }
    if (value != null) {
      return Component.translatableEscape(modifier.get().getTranslationKey() + ".variant", value);
    }
    return null;
  }

  @Override
  public RecordLoadable<ArgumentVariantFormatter> getLoader() {
    return LOADER;
  }
}
