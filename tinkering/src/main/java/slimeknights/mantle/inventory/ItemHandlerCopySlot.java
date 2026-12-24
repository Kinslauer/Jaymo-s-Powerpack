package slimeknights.mantle.inventory;

import net.minecraft.world.entity.player.Player;
import com.jaymostinkering.neo.items.IItemHandler;
import com.jaymostinkering.neo.items.SlotItemHandler;

/** Fixes issues with the item handler slot in NeoForge */
public class ItemHandlerCopySlot extends com.jaymostinkering.neo.items.ItemHandlerCopySlot {
	public ItemHandlerCopySlot(IItemHandler itemHandler, int index, int xPosition, int yPosition) {
		super(itemHandler, index, xPosition, yPosition);
	}

  public ItemHandlerCopySlot(SlotItemHandler slot) {
    super(slot);
  }

  /** Fixes calls to {@link #allowModification(Player)} failing when the slot is empty. Used by JEI to determine whether a slot is valid for recipe transfer. */
  @Override
  public boolean mayPickup(Player playerIn) {
    return getItem().isEmpty() || super.mayPickup(playerIn);
  }
}
