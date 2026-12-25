package slimeknights.tconstruct.library.recipe.modifiers.adding.variant;

import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.network.chat.Component;
import com.jaymostinkering.neo.common.MutableDataComponentHolder;
import slimeknights.mantle.data.loadable.record.RecordLoadable;
import slimeknights.tconstruct.library.json.TypedDataComponentLoadable;
import slimeknights.tconstruct.library.modifiers.ModifierHolder;

import java.util.Objects;

/**
 * {@link SwappableVariant} using arbitrary data components.
 * Components may only be used in this module if they are not {@link slimeknights.tconstruct.library.tools.stack.ToolStack#isDisallowed(DataComponentType)}.
 */
public record SwappableDataComponent<T>(TypedDataComponent<T> component) implements SwappableVariant {
  public static final RecordLoadable<SwappableDataComponent<?>> LOADER = RecordLoadable.create(
    TypedDataComponentLoadable.ALLOWED.directField(SwappableDataComponent::component),
    SwappableDataComponent::new);

  public SwappableDataComponent(DataComponentType<T> type, T value) {
    this(new TypedDataComponent<>(type, value));
  }

  @Override
  public boolean isPresent(DataComponentHolder tool, ModifierHolder modifier) {
    return Objects.equals(tool.get(component.type()), component.value());
  }

  @Override
  public void applyToTool(MutableDataComponentHolder tool, ModifierHolder modifier) {
    tool.set(component.type(), component.value());
  }

  @Override
  public void removeFromTool(MutableDataComponentHolder tool, ModifierHolder modifier) {
    tool.remove(component.type());
  }

  @Override
  public Component formatVariant(ModifierHolder modifier) {
    return Component.translatableEscape(modifier.get().getTranslationKey() + ".variant", component.value());
  }

  @Override
  public RecordLoadable<SwappableDataComponent<?>> getLoader() {
    return LOADER;
  }
}
