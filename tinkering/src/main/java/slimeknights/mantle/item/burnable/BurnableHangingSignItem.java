package slimeknights.mantle.item.burnable;

import com.jaymostinkering.neo.common.Fuel;
import net.minecraft.world.item.HangingSignItem;

import net.minecraft.world.level.block.Block;


/**
 * Hanging sign item with a burn time. Used in {@link slimeknights.mantle.registration.object.WoodBlockObject} registration.
 * @see BurnableBlockItem
 * @see BurnableSignItem
 */
public class BurnableHangingSignItem extends HangingSignItem {
  /** Burn time is the cooking fuel component, see {@link Fuel} */
  public BurnableHangingSignItem(Properties properties, Block hangingBlock, Block wallBlock, int burnTime) {
    Runnable restore = Fuel.burn(properties, burnTime);
    super(hangingBlock, wallBlock, properties);
    restore.run();
  }
}
