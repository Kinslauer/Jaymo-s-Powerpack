package com.jaymostinkering.neo.items;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Helpers for item handlers, as NeoForge's ItemHandlerHelper */
public final class ItemHandlerHelper {
  private ItemHandlerHelper() {}

  /** Copies the stack with a new count, or empty when the count is zero */
  public static ItemStack copyStackWithSize(ItemStack stack, int size) {
    return size == 0 ? ItemStack.EMPTY : stack.copyWithCount(size);
  }

  /** Gives the player the stack, dropping what doesn't fit */
  public static void giveItemToPlayer(Player player, ItemStack stack) {
    giveItemToPlayer(player, stack, -1);
  }

  /** Gives the player the stack, trying a preferred slot first and dropping what doesn't fit */
  public static void giveItemToPlayer(Player player, ItemStack stack, int preferredSlot) {
    if (stack.isEmpty() || player.level().isClientSide()) {
      return;
    }
    Inventory inventory = player.getInventory();
    ItemStack remainder = stack.copy();
    boolean gave = false;
    if (preferredSlot >= 0 && preferredSlot < inventory.getNonEquipmentItems().size() && inventory.getItem(preferredSlot).isEmpty()) {
      inventory.setItem(preferredSlot, remainder);
      remainder = ItemStack.EMPTY;
      gave = true;
    }
    if (!remainder.isEmpty()) {
      int before = remainder.getCount();
      inventory.add(remainder);
      gave = remainder.getCount() != before;
    }
    if (gave) {
      player.level().playSound(null, player.getX(), player.getY() + 0.5, player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2f,
        ((player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.7f + 1) * 2);
    }
    if (!remainder.isEmpty()) {
      ItemEntity entity = new ItemEntity(player.level(), player.getX(), player.getY() + 0.5, player.getZ(), remainder);
      entity.setPickUpDelay(40);
      entity.setDeltaMovement(entity.getDeltaMovement().multiply(0, 1, 0));
      player.level().addFreshEntity(entity);
    }
  }

  /** Puts the stack into the handler, filling slots in order; returns what is left over */
  public static ItemStack insertItem(IItemHandler dest, ItemStack stack, boolean simulate) {
    if (dest == null || stack.isEmpty()) {
      return stack;
    }
    for (int i = 0; i < dest.getSlots(); i++) {
      stack = dest.insertItem(i, stack, simulate);
      if (stack.isEmpty()) {
        return ItemStack.EMPTY;
      }
    }
    return stack;
  }

  /** Puts the stack in, stacking onto matching slots first */
  public static ItemStack insertItemStacked(IItemHandler inventory, ItemStack stack, boolean simulate) {
    if (inventory == null || stack.isEmpty()) {
      return stack;
    }
    if (!stack.isStackable()) {
      return insertItem(inventory, stack, simulate);
    }
    int sizeInventory = inventory.getSlots();
    for (int i = 0; i < sizeInventory; i++) {
      ItemStack slot = inventory.getStackInSlot(i);
      if (ItemStack.isSameItemSameComponents(slot, stack)) {
        stack = inventory.insertItem(i, stack, simulate);
        if (stack.isEmpty()) {
          return ItemStack.EMPTY;
        }
      }
    }
    if (!stack.isEmpty()) {
      for (int i = 0; i < sizeInventory; i++) {
        if (inventory.getStackInSlot(i).isEmpty()) {
          stack = inventory.insertItem(i, stack, simulate);
          if (stack.isEmpty()) {
            return ItemStack.EMPTY;
          }
        }
      }
    }
    return stack;
  }
}
