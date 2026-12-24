package com.jaymostinkering.neo.common.extensions;

import com.jaymostinkering.neo.common.MenuOpener;
import com.jaymostinkering.neo.network.IContainerFactory;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;

/** Stands in for NeoForge's menu type factory, using Fabric's extended menu types to carry the extra data */
public interface IMenuTypeExtension {
  /** Makes a menu type whose client side reads the bytes written by {@link MenuOpener#open} */
  static <T extends AbstractContainerMenu> MenuType<T> create(IContainerFactory<T> factory) {
    return new ExtendedMenuType<>((id, inventory, data) -> factory.create(id, inventory, data.toBuffer(inventory.player.registryAccess())), MenuOpener.Data.STREAM_CODEC);
  }
}
