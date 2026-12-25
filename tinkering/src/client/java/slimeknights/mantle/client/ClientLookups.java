package slimeknights.mantle.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/** The client side of {@link SafeClientAccess} */
public final class ClientLookups implements SafeClientAccess.Lookups {
  @Override
  public TooltipKey getPressedKey() {
    Minecraft minecraft = Minecraft.getInstance();
    if (minecraft.hasShiftDown()) {
      return TooltipKey.SHIFT;
    }
    if (minecraft.hasControlDown()) {
      return TooltipKey.CONTROL;
    }
    if (minecraft.hasAltDown()) {
      return TooltipKey.ALT;
    }
    return TooltipKey.NORMAL;
  }

  @Nullable
  @Override
  public Player getClientPlayer() {
    return Minecraft.getInstance().player;
  }

  @Nullable
  @Override
  public Level getClientLevel() {
    return Minecraft.getInstance().level;
  }

  @Override
  public boolean isAdvancedTooltip() {
    return Minecraft.getInstance().options.advancedItemTooltips;
  }
}
