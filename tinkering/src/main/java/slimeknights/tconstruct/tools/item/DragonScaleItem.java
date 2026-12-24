package slimeknights.tconstruct.tools.item;

import net.minecraft.world.item.ItemStack;
import com.jaymostinkering.neo.common.extensions.IItemExtension;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import slimeknights.mantle.item.tooltip.TooltipItem;

/** Explosion immune tooltip item */
public class DragonScaleItem extends TooltipItem implements IItemExtension {
  public DragonScaleItem(Properties properties) {
    super(properties);
  }

  @Override
  public boolean canBeHurtBy(ItemStack stack, DamageSource damageSource) {
    return !damageSource.is(DamageTypeTags.IS_EXPLOSION);
  }
}
