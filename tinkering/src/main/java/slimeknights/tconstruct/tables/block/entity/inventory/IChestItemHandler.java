package slimeknights.tconstruct.tables.block.entity.inventory;

import net.minecraft.nbt.CompoundTag;
import com.jaymostinkering.neo.common.util.INBTSerializable;
import com.jaymostinkering.neo.items.IItemHandlerModifiable;
import slimeknights.mantle.block.entity.MantleBlockEntity;

/** Interface for tinker chest TEs */
public interface IChestItemHandler extends IItemHandlerModifiable, INBTSerializable<CompoundTag>, IScalingContainer {
  /** Sets the parent of this block */
  void setParent(MantleBlockEntity parent);

  /** Removes all stacks in the inventory */
  void clear();

  /** If true, inventory is copied to the dropped item */
  default boolean keepsInventory() {
    return false;
  }
}
