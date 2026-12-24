package slimeknights.tconstruct.tools.modules.cosmetic;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import slimeknights.mantle.data.loadable.Loadable;
import slimeknights.tconstruct.library.json.TinkerLoadables;

/**
 * Gets the component used to store armor trim. Used by {@link slimeknights.tconstruct.tools.recipe.ArmorTrimRecipe}.
 */
public interface TrimComponentHook {
  /** Loadable for the trim component */
  Loadable<DataComponentType<ArmorTrim>> TRIM_COMPONENT = TinkerLoadables.componentWithCodec(ArmorTrim.CODEC, "armor trim");

  /** Gets the component to store armor trim. */
  DataComponentType<ArmorTrim> getTrimComponent();
}
