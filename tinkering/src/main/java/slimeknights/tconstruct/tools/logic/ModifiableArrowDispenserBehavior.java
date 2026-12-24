package slimeknights.tconstruct.tools.logic;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.Vec3;
import slimeknights.tconstruct.tools.entity.ModifiableArrow;

/** Dispenser behavior for a modifiable arrow item, firing as vanilla dispensers fire arrows */
public class ModifiableArrowDispenserBehavior extends DefaultDispenseItemBehavior {
  public static final ModifiableArrowDispenserBehavior INSTANCE = new ModifiableArrowDispenserBehavior();

  private ModifiableArrowDispenserBehavior() {}

  @Override
  public ItemStack execute(BlockSource source, ItemStack dispensed) {
    ServerLevel level = source.level();
    Direction direction = source.state().getValue(DispenserBlock.FACING);
    Position position = DispenserBlock.getDispensePosition(source, 0.7, new Vec3(0.0, 0.1, 0.0));
    ModifiableArrow arrow = new ModifiableArrow(level, position.x(), position.y(), position.z());
    arrow.onCreate(dispensed, null);
    arrow.pickup = Pickup.ALLOWED;
    Projectile.spawnProjectileUsingShoot(arrow, level, dispensed, direction.getStepX(), direction.getStepY(), direction.getStepZ(), 1.1f, 6.0f);
    dispensed.shrink(1);
    return dispensed;
  }

  @Override
  protected void playSound(BlockSource source) {
    source.level().levelEvent(1002, source.pos(), 0);
  }
}
