package slimeknights.mantle.item.burnable;

import com.jaymostinkering.neo.common.Fuel;
import net.minecraft.core.Direction;
import net.minecraft.world.item.StandingAndWallBlockItem;

import net.minecraft.world.level.block.Block;


/**
 * Sign item with a burn time. Used in {@link slimeknights.mantle.registration.object.WoodBlockObject} registration.
 * @see BurnableBlockItem
 * @see BurnableHangingSignItem
 */
public class BurnableSignItem extends StandingAndWallBlockItem {
  /** Burn time is the cooking fuel component, see {@link Fuel} */
  public BurnableSignItem(Properties properties, Block floorBlock, Block wallBlock, int burnTime) {
    Runnable restore = Fuel.burn(properties, burnTime);
    super(floorBlock, wallBlock, Direction.DOWN, properties);
    restore.run();
  }
}
