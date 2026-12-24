package slimeknights.mantle.item.burnable;

import com.jaymostinkering.neo.common.Fuel;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;


/**
 * Block item with a burn time. Used in {@link slimeknights.mantle.registration.object.WoodBlockObject} registration.
 * @see BurnableSignItem
 * @see BurnableHangingSignItem
 * @see BurnableTallBlockItem
 */
public class BurnableBlockItem extends BlockItem {
  /** Burn time is the cooking fuel component, see {@link Fuel} */
  public BurnableBlockItem(Block block, Properties properties, int burnTime) {
    Runnable restore = Fuel.burn(properties, burnTime);
    super(block, properties);
    restore.run();
  }
}
