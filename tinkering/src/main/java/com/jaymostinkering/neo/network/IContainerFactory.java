package com.jaymostinkering.neo.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** Stands in for NeoForge's menu factory that reads extra data the server wrote when opening the menu */
@FunctionalInterface
public interface IContainerFactory<T extends AbstractContainerMenu> {
  T create(int windowId, Inventory inv, RegistryFriendlyByteBuf data);
}
