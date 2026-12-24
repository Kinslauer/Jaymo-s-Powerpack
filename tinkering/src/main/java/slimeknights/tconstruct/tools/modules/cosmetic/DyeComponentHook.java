package slimeknights.tconstruct.tools.modules.cosmetic;

import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.TextColor;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.tconstruct.library.json.TinkerLoadables;

import javax.annotation.Nullable;

/**
 * Gets the component used to store armor trim. Used by {@link net.minecraft.world.item.crafting.ArmorDyeRecipe}.
 */
public interface DyeComponentHook {
  /** Loadable for the trim component */
  Loadable<DataComponentType<TextColor>> DYE_COMPONENT = TinkerLoadables.componentWithCodec(TextColor.CODEC, "armor trim");

  /** Gets the component to store armor trim. */
  DataComponentType<TextColor> dyeComponent();

  /** Gets the current dye on the tool */
  @Nullable
  default TextColor getDye(DataComponentHolder tool) {
    return tool.get(dyeComponent());
  }

  /** Gets the current dye color on the tool, or null if absent */
  @Nullable
  default Integer getDyeCacheKey(DataComponentHolder tool) {
    TextColor color = getDye(tool);
    return color == null ? null : color.getValue();
  }
}
