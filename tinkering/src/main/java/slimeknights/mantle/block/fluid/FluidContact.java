package slimeknights.mantle.block.fluid;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Stands in for NeoForge's {@code getFluidTypeHeight(type) > 0}: 26.3 calls a block's entity hook for its whole space, not just the fluid */
final class FluidContact {
  private FluidContact() {}

  /** Whether the entity reaches into the fluid of this block */
  static boolean touches(BlockState state, Level level, BlockPos pos, Entity entity) {
    return entity.getBoundingBox().minY < pos.getY() + state.getFluidState().getHeight(level, pos);
  }
}
