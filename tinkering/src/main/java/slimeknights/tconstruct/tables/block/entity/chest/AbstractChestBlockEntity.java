package slimeknights.tconstruct.tables.block.entity.chest;

import com.jaymostinkering.neo.items.ContainerContents;
import net.minecraft.world.level.storage.ValueInput;
import com.jaymostinkering.neo.common.util.TagBridge;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.world.level.storage.ValueOutput;
import lombok.Getter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.mantle.block.entity.NameableBlockEntity;
import slimeknights.tconstruct.tables.block.entity.inventory.IChestItemHandler;
import slimeknights.tconstruct.tables.menu.TinkerChestContainerMenu;

import javax.annotation.Nullable;
import java.util.List;

/** Shared base logic for all Tinkers' chest tile entities */
public abstract class AbstractChestBlockEntity extends NameableBlockEntity {
  private static final String KEY_ITEMS = "Items";

  @Getter
  private final IChestItemHandler itemHandler;
  protected AbstractChestBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Component name, IChestItemHandler itemHandler) {
    super(type, pos, state, name);
    itemHandler.setParent(this);
    this.itemHandler = itemHandler;
  }

  @Nullable
  @Override
  public AbstractContainerMenu createMenu(int menuId, Inventory playerInventory, Player playerEntity) {
    return new TinkerChestContainerMenu(menuId, playerInventory, this);
  }

  /**
   * Checks if the given item should be inserted into the chest on interact
   * @param player    Player inserting
   * @param heldItem  Stack to insert
   * @return  Return true
   */
  public boolean canInsert(Player player, ItemStack heldItem) {
    return true;
  }

  @Override
  protected void collectImplicitComponents(DataComponentMap.Builder components) {
    super.collectImplicitComponents(components);

    // copy inventory to item if requested
    if (itemHandler.keepsInventory()) {
      int size = itemHandler.getSlots();
      List<ItemStack> stacks = NonNullList.withSize(size, ItemStack.EMPTY);
      boolean hasAny = false;
      for (int i = 0; i < size; i++) {
        ItemStack stack = itemHandler.getStackInSlot(i);
        if (!stack.isEmpty()) {
          hasAny = true;
          stacks.set(i, stack);
        }
      }
      if (hasAny) {
        components.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stacks));
      }
    }
  }

  @Override
  protected void applyImplicitComponents(DataComponentGetter components) {
    super.applyImplicitComponents(components);

    // if the stack has items on it, copy them over
    ItemContainerContents contents = components.get(DataComponents.CONTAINER);
    if (contents != null) {
      itemHandler.clear();
      int max = Math.min(contents.size(), itemHandler.getSlots());
      for (int i = 0; i < max; i++) {
        ItemStack stack = ContainerContents.get(contents, i);
        if (!stack.isEmpty()) {
          itemHandler.setStackInSlot(i, stack);
        }
      }
    }
  }

  @Override
  public void removeComponentsFromTag(ValueOutput tag) {
    super.removeComponentsFromTag(tag);
    if (itemHandler.keepsInventory()) {
      tag.discard(KEY_ITEMS);
    }
  }

  @Override
  public void saveAdditional(ValueOutput output) {
    super.saveAdditional(output);
    CompoundTag tags = new CompoundTag();
    HolderLookup.Provider registries = TagBridge.registries(level);
    // move the items from the serialized result
    // we don't care about the size and need it here for compat with old worlds
    CompoundTag handlerNBT = itemHandler.serializeNBT(registries);
    tags.put(KEY_ITEMS, handlerNBT.getList(KEY_ITEMS, Tag.TAG_COMPOUND));
    TagBridge.write(output, tags);
  }

  @Override
  protected void loadAdditional(ValueInput input) {
    super.loadAdditional(input);
    CompoundTag tags = TagBridge.read(input);
    HolderLookup.Provider registries = input.lookup();
    // copy in just the items key for deserializing, don't want to change the size
    CompoundTag handlerNBT = new CompoundTag();
    handlerNBT.put(KEY_ITEMS, tags.getList(KEY_ITEMS, Tag.TAG_COMPOUND));
    itemHandler.deserializeNBT(registries, handlerNBT);
  }
}
