package com.jaymostinkering.neo.transfer;

import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.items.IItemHandler;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Joins Mantle's item handlers to Fabric's item transfer API both ways, so hoppers and pipes reach our blocks and our
 * blocks reach slotted storages from elsewhere.
 */
public final class ItemTransfer {
  private ItemTransfer() {}

  /** Hooks both directions up; call once at mod init */
  public static void init() {
    Capabilities.ItemHandler.BLOCK.addFallback((level, pos, state, be, side) -> {
      Storage<ItemVariant> storage = ItemStorage.SIDED.find(level, pos, state, be, side);
      if (storage instanceof SlottedStorage<ItemVariant> slotted && !(storage instanceof HandlerStorage)) {
        return new StorageHandler(slotted);
      }
      return null;
    });
    ItemStorage.SIDED.registerFallback((level, pos, state, be, side) -> {
      IItemHandler handler = Capabilities.ItemHandler.BLOCK.getRegisteredCapability(level, pos, state, be, side);
      return handler == null ? null : new HandlerStorage(handler);
    });
  }

  /** A slotted Fabric storage as an item handler */
  private record StorageHandler(SlottedStorage<ItemVariant> storage) implements IItemHandler {
    @Override
    public int getSlots() {
      return storage.getSlotCount();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
      SingleSlotStorage<ItemVariant> view = storage.getSlot(slot);
      return view.isResourceBlank() ? ItemStack.EMPTY : view.getResource().toStack((int) view.getAmount());
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
      if (stack.isEmpty()) {
        return ItemStack.EMPTY;
      }
      try (Transaction transaction = TransactionHelper.open()) {
        long inserted = storage.getSlot(slot).insert(ItemVariant.of(stack), stack.getCount(), transaction);
        if (!simulate) {
          transaction.commit();
        }
        return stack.copyWithCount(stack.getCount() - (int) inserted);
      }
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
      SingleSlotStorage<ItemVariant> view = storage.getSlot(slot);
      if (amount <= 0 || view.isResourceBlank()) {
        return ItemStack.EMPTY;
      }
      ItemVariant variant = view.getResource();
      try (Transaction transaction = TransactionHelper.open()) {
        long extracted = view.extract(variant, amount, transaction);
        if (!simulate) {
          transaction.commit();
        }
        return extracted == 0 ? ItemStack.EMPTY : variant.toStack((int) extracted);
      }
    }

    @Override
    public int getSlotLimit(int slot) {
      return (int) Math.min(Integer.MAX_VALUE, storage.getSlot(slot).getCapacity());
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
      return true;
    }
  }

  /** An item handler shown to Fabric; a change is made at once and undone if the transaction is cancelled */
  private record HandlerStorage(IItemHandler handler) implements Storage<ItemVariant> {
    @Override
    public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
      if (resource.isBlank() || maxAmount <= 0) {
        return 0;
      }
      int asked = (int) Math.min(maxAmount, Integer.MAX_VALUE);
      long total = 0;
      for (int slot = 0; slot < handler.getSlots() && total < asked; slot++) {
        int count = (int) Math.min(asked - total, resource.getItem().getDefaultMaxStackSize());
        ItemStack left = handler.insertItem(slot, resource.toStack(count), false);
        int put = count - left.getCount();
        if (put > 0) {
          int undoSlot = slot;
          transaction.addCloseCallback((context, result) -> {
            if (result.wasAborted()) {
              handler.extractItem(undoSlot, put, false);
            }
          });
          total += put;
        }
      }
      return total;
    }

    @Override
    public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
      if (resource.isBlank() || maxAmount <= 0) {
        return 0;
      }
      long total = 0;
      for (int slot = 0; slot < handler.getSlots() && total < maxAmount; slot++) {
        if (!resource.matches(handler.getStackInSlot(slot))) {
          continue;
        }
        ItemStack taken = handler.extractItem(slot, (int) Math.min(maxAmount - total, Integer.MAX_VALUE), false);
        if (!taken.isEmpty()) {
          int undoSlot = slot;
          ItemStack undo = taken.copy();
          transaction.addCloseCallback((context, result) -> {
            if (result.wasAborted()) {
              handler.insertItem(undoSlot, undo, false);
            }
          });
          total += taken.getCount();
        }
      }
      return total;
    }

    @Override
    public Iterator<StorageView<ItemVariant>> iterator() {
      List<StorageView<ItemVariant>> views = new ArrayList<>();
      for (int i = 0; i < handler.getSlots(); i++) {
        views.add(new SlotView(this, i));
      }
      return views.iterator();
    }
  }

  private record SlotView(HandlerStorage storage, int slot) implements StorageView<ItemVariant> {
    @Override
    public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
      ItemStack inSlot = storage.handler.getStackInSlot(slot);
      if (!resource.matches(inSlot)) {
        return 0;
      }
      ItemStack taken = storage.handler.extractItem(slot, (int) Math.min(maxAmount, Integer.MAX_VALUE), false);
      if (!taken.isEmpty()) {
        ItemStack undo = taken.copy();
        transaction.addCloseCallback((context, result) -> {
          if (result.wasAborted()) {
            storage.handler.insertItem(slot, undo, false);
          }
        });
      }
      return taken.getCount();
    }

    @Override
    public boolean isResourceBlank() {
      return storage.handler.getStackInSlot(slot).isEmpty();
    }

    @Override
    public ItemVariant getResource() {
      return ItemVariant.of(storage.handler.getStackInSlot(slot));
    }

    @Override
    public long getAmount() {
      return storage.handler.getStackInSlot(slot).getCount();
    }

    @Override
    public long getCapacity() {
      return storage.handler.getSlotLimit(slot);
    }
  }
}
