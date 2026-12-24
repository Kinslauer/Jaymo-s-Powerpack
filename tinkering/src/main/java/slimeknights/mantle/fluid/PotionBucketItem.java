package slimeknights.mantle.fluid;

import lombok.Getter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.material.Fluid;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.FluidType;
import com.jaymostinkering.neo.fluids.capability.wrappers.FluidBucketWrapper;
import slimeknights.mantle.util.TranslationHelper;

/**
 * Implements filling a bucket with a potion fluid. Drinking it takes three times as long as a bottle and its effects
 * last two and a half times as long; vanilla's consumable and potion duration scale components do the work.
 */
@Getter
public class PotionBucketItem extends PotionItem {
  /** Effect duration compared to a potion bottle */
  public static final float DURATION_SCALE = 2.5f;

  private final Fluid fluid;
  public PotionBucketItem(Fluid fluid, Properties builder) {
    super(builder
      .stacksTo(1)
      .component(DataComponents.POTION_CONTENTS, PotionContents.EMPTY)
      .component(DataComponents.POTION_DURATION_SCALE, DURATION_SCALE)
      .component(DataComponents.CONSUMABLE, Consumables.defaultDrink().consumeSeconds(4.8f).build())
      .usingConvertsTo(Items.BUCKET));
    this.fluid = fluid;
  }

  @Override
  public Component getName(ItemStack stack) {
    String baseKey = getDescriptionId();
    PotionContents potion = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
    Component bucketName = potion.getName(baseKey + ".effect.");
    if (bucketName.getContents() instanceof TranslatableContents translatable && TranslationHelper.canTranslate(translatable.getKey())) {
      return bucketName;
    }
    // default to filling with the contents
    return Component.translatable(baseKey + ".contents", potion.getName("item.minecraft.potion.effect."));
  }

  @Override
  public ItemStack getDefaultInstance() {
    ItemStack stack = new ItemStack(this);
    stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.AWKWARD));
    return stack;
  }


  /** Fluid handler capability for the potion bucket */
  public static class PotionBucketWrapper extends FluidBucketWrapper {
    private final Fluid fluid;
    public PotionBucketWrapper(Fluid fluid, ItemStack container) {
      super(container);
      this.fluid = fluid;
    }

    @Override
    public FluidStack getFluid() {
      FluidStack fluid = new FluidStack(this.fluid, FluidType.BUCKET_VOLUME);
      fluid.applyComponents(container.getComponentsPatch());
      return fluid;
    }
  }
}
