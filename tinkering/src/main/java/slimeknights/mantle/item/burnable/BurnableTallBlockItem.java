package slimeknights.mantle.item.burnable;

import com.jaymostinkering.neo.common.Fuel;

import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.level.block.Block;


/**
 * Tall block item with a burn time, used for doors. Used in {@link slimeknights.mantle.registration.object.WoodBlockObject} registration.
 * @see BurnableBlockItem
 */
public class BurnableTallBlockItem extends DoubleHighBlockItem {
  /** Burn time is the cooking fuel component, see {@link Fuel} */
  public BurnableTallBlockItem(Block block, Properties properties, int burnTime) {
    Runnable restore = Fuel.burn(properties, burnTime);
    super(block, properties);
    restore.run();
  }
}
