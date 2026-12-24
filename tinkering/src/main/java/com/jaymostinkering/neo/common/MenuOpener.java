package com.jaymostinkering.neo.common;

import com.jaymostinkering.neo.common.extensions.IMenuTypeExtension;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.jspecify.annotations.Nullable;

import java.util.OptionalInt;
import java.util.function.Consumer;

/**
 * Stands in for NeoForge's {@code player.openMenu(provider, extraData)}: the bytes written here reach the client's
 * {@link IMenuTypeExtension} factory. Only for menus made by that factory, Fabric refuses extra data for plain types.
 */
public final class MenuOpener {
  private MenuOpener() {}

  /** Opens the menu, writing extra data for the client */
  public static OptionalInt open(Player player, MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extraData) {
    if (!(player instanceof ServerPlayer serverPlayer)) {
      return OptionalInt.empty();
    }
    return serverPlayer.openMenu(new Provider(provider, extraData));
  }

  /** Opens the menu, sending the block position to the client */
  public static OptionalInt open(Player player, MenuProvider provider, BlockPos pos) {
    return open(player, provider, buf -> buf.writeBlockPos(pos));
  }

  /** Raw extra data sent with the menu */
  public record Data(byte[] bytes) {
    public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = ByteBufCodecs.BYTE_ARRAY.map(Data::new, Data::bytes).cast();

    /** Wraps the bytes for reading */
    public RegistryFriendlyByteBuf toBuffer(RegistryAccess access) {
      return new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), access);
    }
  }

  private record Provider(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extraData) implements ExtendedMenuProvider<Data> {
    @Override
    public Data getScreenOpeningData(ServerPlayer player) {
      RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
      try {
        extraData.accept(buf);
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        return new Data(bytes);
      } finally {
        buf.release();
      }
    }

    @Override
    public boolean shouldCloseCurrentScreen() {
      return provider.shouldCloseCurrentScreen();
    }

    @Override
    public Component getDisplayName() {
      return provider.getDisplayName();
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
      return provider.createMenu(id, inventory, player);
    }
  }
}
