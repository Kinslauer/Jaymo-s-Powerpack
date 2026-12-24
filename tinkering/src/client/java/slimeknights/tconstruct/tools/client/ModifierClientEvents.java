package slimeknights.tconstruct.tools.client;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.tools.item.IModifiableDisplay;
import slimeknights.tconstruct.library.modifiers.data.FloatMultiplier;

/** Modifier hooks that run client side */
public class ModifierClientEvents {
  private ModifierClientEvents() {}

  /** Runs the client start-up of the modifier hooks */
  public static void init() {
    // suppress durability from advanced, we display our own
    ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
      if (stack.getItem() instanceof IModifiableDisplay) {
        lines.removeIf(text -> text.getContents() instanceof TranslatableContents translatable && translatable.getKey().equals("item.durability"));
      }
    });
  }

  /**
   * Handles the zoom modifier zooming. Called from the mixin on the player's field of view scale.
   * @param player       Player being viewed through
   * @param fov          Scale the game worked out, with the FOV effects setting already applied
   * @param effectScale  FOV effects setting, 0 to 1
   * @return  Scale with the zoom modifiers applied
   */
  public static float handleZoom(Player player, float fov, float effectScale) {
    float newFov = fov;
    // scaled effects only apply if we have FOV scaling, nothing to do if 0
    if (effectScale > 0) {
      FloatMultiplier scaledZoom = player.getData(TinkerData.SCALED_FOV_MODIFIER);
      // much easier when 1, save some effort
      if (effectScale == 1) {
        newFov *= scaledZoom.getValue();
      } else {
        // unlerp the fov before multiplying to make sure we apply the proper amount
        float original = (fov - 1) / effectScale + 1;
        if (original != 0) {
          newFov *= Mth.lerp(effectScale, 1.0F, scaledZoom.getValue() * original) / original;
        }
      }
    }
    // non-scaled effects are much easier to deal with
    FloatMultiplier constZoom = player.getData(TinkerData.FOV_MODIFIER);
    return newFov * constZoom.getValue();
  }
}
