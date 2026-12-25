package com.jaymostinkering.neo.transfer;

import com.jaymostinkering.neo.capabilities.Capabilities;
import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.fluids.capability.IFluidHandler;
import com.jaymostinkering.neo.fluids.capability.IFluidHandlerItem;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Joins Mantle's fluid handlers to Fabric's transfer API both ways: blocks and items that offer a Fabric fluid storage
 * show up as {@link IFluidHandler}s, and ours show up as Fabric storages, so tanks, pipes and buckets from other mods
 * (and the rest of the pack) work with them. Amounts are millibuckets on our side, droplets on Fabric's.
 */
public final class FluidTransfer {
  private FluidTransfer() {}

  /** Hooks both directions up; call once at mod init */
  public static void init() {
    Capabilities.FluidHandler.BLOCK.addFallback((level, pos, state, be, side) -> {
      Storage<FluidVariant> storage = FluidStorage.SIDED.find(level, pos, state, be, side);
      if (storage == null || storage instanceof HandlerStorage) {
        return null;
      }
      return new StorageHandler(storage);
    });
    Capabilities.FluidHandler.ITEM.addFallback((stack, context) -> {
      StackSlot slot = new StackSlot(stack);
      Storage<FluidVariant> storage = ContainerItemContext.ofSingleSlot(slot).find(FluidStorage.ITEM);
      if (storage == null || storage instanceof ItemHandlerStorage) {
        return null;
      }
      return new StorageItemHandler(storage, slot);
    });
    FluidStorage.SIDED.registerFallback((level, pos, state, be, side) -> {
      IFluidHandler handler = Capabilities.FluidHandler.BLOCK.getRegisteredCapability(level, pos, state, be, side);
      return handler == null ? null : new HandlerStorage(handler);
    });
    FluidStorage.ITEM.registerFallback((stack, context) ->
      Capabilities.FluidHandler.ITEM.isRegistered(stack.getItem()) ? new ItemHandlerStorage(context) : null);
  }

  /** Reads a Fabric fluid storage as a handler */
  public static IFluidHandler fromStorage(Storage<FluidVariant> storage) {
    return storage instanceof HandlerStorage handler ? handler.handler : new StorageHandler(storage);
  }

  /** Shows a handler to Fabric as a fluid storage */
  public static Storage<FluidVariant> toStorage(IFluidHandler handler) {
    return handler instanceof StorageHandler storage ? storage.storage : new HandlerStorage(handler);
  }

  /** A single stack Fabric can read and write while a handler works on it */
  private static final class StackSlot extends SingleStackStorage {
    private ItemStack stack;

    private StackSlot(ItemStack stack) {
      this.stack = stack;
    }

    @Override
    protected ItemStack getStack() {
      return stack;
    }

    @Override
    protected void setStack(ItemStack stack) {
      this.stack = stack;
    }

    @Override
    protected int getCapacity(ItemVariant variant) {
      return Math.max(stack.getCount(), variant.getItem().getDefaultMaxStackSize());
    }
  }

  /** A Fabric storage read as a handler; each storage view is a tank */
  private static class StorageHandler implements IFluidHandler {
    final Storage<FluidVariant> storage;

    StorageHandler(Storage<FluidVariant> storage) {
      this.storage = storage;
    }

    private List<StorageView<FluidVariant>> views() {
      List<StorageView<FluidVariant>> views = new ArrayList<>();
      for (StorageView<FluidVariant> view : storage) {
        views.add(view);
      }
      return views;
    }

    @Override
    public int getTanks() {
      return views().size();
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
      List<StorageView<FluidVariant>> views = views();
      if (tank < 0 || tank >= views.size()) {
        return FluidStack.EMPTY;
      }
      StorageView<FluidVariant> view = views.get(tank);
      return view.isResourceBlank() ? FluidStack.EMPTY : FluidStack.fromDroplets(view.getResource(), view.getAmount());
    }

    @Override
    public int getTankCapacity(int tank) {
      List<StorageView<FluidVariant>> views = views();
      return tank < 0 || tank >= views.size() ? 0 : FluidStack.toMb(views.get(tank).getCapacity());
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
      return storage.supportsInsertion();
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
      if (resource.isEmpty() || !storage.supportsInsertion()) {
        return 0;
      }
      try (Transaction transaction = TransactionHelper.open()) {
        long inserted = storage.insert(resource.toVariant(), resource.droplets(), transaction);
        // only whole millibuckets move, so undo any part of one
        long whole = inserted - inserted % FluidStack.DROPLETS_PER_MB;
        if (whole != inserted) {
          transaction.abort();
          if (whole == 0) {
            return 0;
          }
          return fill(resource.copyWithAmount(FluidStack.toMb(whole)), action);
        }
        if (action.execute()) {
          transaction.commit();
        }
        return FluidStack.toMb(whole);
      }
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
      if (resource.isEmpty() || !storage.supportsExtraction()) {
        return FluidStack.EMPTY;
      }
      return extract(resource.toVariant(), resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
      if (maxDrain <= 0 || !storage.supportsExtraction()) {
        return FluidStack.EMPTY;
      }
      for (StorageView<FluidVariant> view : storage.nonEmptyViews()) {
        FluidStack drained = extract(view.getResource(), maxDrain, action);
        if (!drained.isEmpty()) {
          return drained;
        }
      }
      return FluidStack.EMPTY;
    }

    private FluidStack extract(FluidVariant variant, int amount, FluidAction action) {
      try (Transaction transaction = TransactionHelper.open()) {
        long extracted = storage.extract(variant, FluidStack.toDroplets(amount), transaction);
        long whole = extracted - extracted % FluidStack.DROPLETS_PER_MB;
        if (whole != extracted) {
          transaction.abort();
          return whole == 0 ? FluidStack.EMPTY : extract(variant, FluidStack.toMb(whole), action);
        }
        if (action.execute()) {
          transaction.commit();
        }
        return FluidStack.fromDroplets(variant, whole);
      }
    }
  }

  /** A Fabric item fluid storage read as an item handler, working on its own copy of the stack */
  private static final class StorageItemHandler extends StorageHandler implements IFluidHandlerItem {
    private final StackSlot slot;

    StorageItemHandler(Storage<FluidVariant> storage, StackSlot slot) {
      super(storage);
      this.slot = slot;
    }

    @Override
    public ItemStack getContainer() {
      return slot.stack;
    }
  }

  /**
   * A handler shown to Fabric as a storage. Handlers can't snapshot, so a change is made at once and undone if the
   * transaction is cancelled.
   */
  private static final class HandlerStorage implements Storage<FluidVariant> {
    private final IFluidHandler handler;

    private HandlerStorage(IFluidHandler handler) {
      this.handler = handler;
    }

    @Override
    public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
      int mb = (int) Math.min(Integer.MAX_VALUE, maxAmount / FluidStack.DROPLETS_PER_MB);
      if (resource.isBlank() || mb <= 0) {
        return 0;
      }
      FluidStack stack = FluidStack.fromDroplets(resource, FluidStack.toDroplets(mb));
      int filled = handler.fill(stack, IFluidHandler.FluidAction.EXECUTE);
      if (filled > 0) {
        FluidStack undo = stack.copyWithAmount(filled);
        transaction.addCloseCallback((context, result) -> {
          if (result.wasAborted()) {
            handler.drain(undo, IFluidHandler.FluidAction.EXECUTE);
          }
        });
      }
      return FluidStack.toDroplets(filled);
    }

    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
      int mb = (int) Math.min(Integer.MAX_VALUE, maxAmount / FluidStack.DROPLETS_PER_MB);
      if (resource.isBlank() || mb <= 0) {
        return 0;
      }
      FluidStack drained = handler.drain(FluidStack.fromDroplets(resource, FluidStack.toDroplets(mb)), IFluidHandler.FluidAction.EXECUTE);
      if (!drained.isEmpty()) {
        FluidStack undo = drained.copy();
        transaction.addCloseCallback((context, result) -> {
          if (result.wasAborted()) {
            handler.fill(undo, IFluidHandler.FluidAction.EXECUTE);
          }
        });
      }
      return drained.droplets();
    }

    @Override
    public Iterator<StorageView<FluidVariant>> iterator() {
      List<StorageView<FluidVariant>> views = new ArrayList<>();
      for (int i = 0; i < handler.getTanks(); i++) {
        views.add(new TankView(handler, i));
      }
      return views.iterator();
    }
  }

  /** One tank of a handler, as Fabric sees it */
  private record TankView(IFluidHandler handler, int tank) implements StorageView<FluidVariant> {
    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
      FluidStack inTank = handler.getFluidInTank(tank);
      if (inTank.isEmpty() || !inTank.toVariant().equals(resource)) {
        return 0;
      }
      return new HandlerStorage(handler).extract(resource, maxAmount, transaction);
    }

    @Override
    public boolean isResourceBlank() {
      return handler.getFluidInTank(tank).isEmpty();
    }

    @Override
    public FluidVariant getResource() {
      return handler.getFluidInTank(tank).toVariant();
    }

    @Override
    public long getAmount() {
      return handler.getFluidInTank(tank).droplets();
    }

    @Override
    public long getCapacity() {
      return FluidStack.toDroplets(handler.getTankCapacity(tank));
    }
  }

  /**
   * One of our item handlers shown to Fabric. Each change works on a copy of the stack in the context and swaps the
   * result into it, so Fabric's transaction rules hold.
   */
  private static final class ItemHandlerStorage implements Storage<FluidVariant> {
    private final ContainerItemContext context;

    private ItemHandlerStorage(ContainerItemContext context) {
      this.context = context;
    }

    @Nullable
    private IFluidHandlerItem handler() {
      ItemVariant variant = context.getItemVariant();
      if (variant.isBlank() || context.getAmount() <= 0) {
        return null;
      }
      return Capabilities.FluidHandler.ITEM.getRegisteredCapability(variant.toStack(1));
    }

    @Override
    public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
      IFluidHandlerItem handler = handler();
      int mb = (int) Math.min(Integer.MAX_VALUE, maxAmount / FluidStack.DROPLETS_PER_MB);
      if (handler == null || resource.isBlank() || mb <= 0) {
        return 0;
      }
      int filled = handler.fill(FluidStack.fromDroplets(resource, FluidStack.toDroplets(mb)), IFluidHandler.FluidAction.EXECUTE);
      if (filled > 0 && context.exchange(ItemVariant.of(handler.getContainer()), 1, transaction) == 1) {
        return FluidStack.toDroplets(filled);
      }
      return 0;
    }

    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
      IFluidHandlerItem handler = handler();
      int mb = (int) Math.min(Integer.MAX_VALUE, maxAmount / FluidStack.DROPLETS_PER_MB);
      if (handler == null || resource.isBlank() || mb <= 0) {
        return 0;
      }
      FluidStack drained = handler.drain(FluidStack.fromDroplets(resource, FluidStack.toDroplets(mb)), IFluidHandler.FluidAction.EXECUTE);
      if (!drained.isEmpty() && context.exchange(ItemVariant.of(handler.getContainer()), 1, transaction) == 1) {
        return drained.droplets();
      }
      return 0;
    }

    @Override
    public Iterator<StorageView<FluidVariant>> iterator() {
      IFluidHandlerItem handler = handler();
      if (handler == null) {
        return java.util.Collections.emptyIterator();
      }
      List<StorageView<FluidVariant>> views = new ArrayList<>();
      for (int i = 0; i < handler.getTanks(); i++) {
        FluidStack fluid = handler.getFluidInTank(i);
        long capacity = FluidStack.toDroplets(handler.getTankCapacity(i));
        views.add(new ItemTankView(this, fluid, capacity));
      }
      return views.iterator();
    }
  }

  /** A read view of one tank in an item, draining through the item's storage */
  private record ItemTankView(ItemHandlerStorage storage, FluidStack fluid, long capacity) implements StorageView<FluidVariant> {
    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
      return fluid.isEmpty() || !fluid.toVariant().equals(resource) ? 0 : storage.extract(resource, maxAmount, transaction);
    }

    @Override
    public boolean isResourceBlank() {
      return fluid.isEmpty();
    }

    @Override
    public FluidVariant getResource() {
      return fluid.toVariant();
    }

    @Override
    public long getAmount() {
      return fluid.droplets();
    }

    @Override
    public long getCapacity() {
      return capacity;
    }
  }
}
