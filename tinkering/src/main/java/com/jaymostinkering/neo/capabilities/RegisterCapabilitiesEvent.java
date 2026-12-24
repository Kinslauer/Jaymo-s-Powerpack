package com.jaymostinkering.neo.capabilities;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiFunction;

/**
 * Where capability providers are registered, as NeoForge's RegisterCapabilitiesEvent. Listeners added to
 * {@link com.jaymostinkering.neo.bus.IEventBus#MOD} for this class run once, after registration.
 */
public final class RegisterCapabilitiesEvent {
  public <T, C, BE extends BlockEntity> void registerBlockEntity(BlockCapability<T, C> capability, BlockEntityType<BE> type, BiFunction<? super BE, C, @Nullable T> provider) {
    capability.registerBlockEntity(type, provider);
  }

  public <T, C> void registerBlock(BlockCapability<T, C> capability, IBlockCapabilityProvider<T, C> provider, Block... blocks) {
    capability.registerBlock(provider, blocks);
  }

  public <T, C> void registerItem(ItemCapability<T, C> capability, ICapabilityProvider<net.minecraft.world.item.ItemStack, C, T> provider, ItemLike... items) {
    for (ItemLike item : items) {
      Item asItem = item.asItem();
      capability.register(provider, asItem);
    }
  }

  public boolean isBlockRegistered(BlockCapability<?, ?> capability, Block block) {
    return capability.isRegistered(block);
  }

  public boolean isItemRegistered(ItemCapability<?, ?> capability, Item item) {
    return capability.isRegistered(item);
  }
}
