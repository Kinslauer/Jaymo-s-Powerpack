package slimeknights.tconstruct.tools.client;

import com.jaymostinkering.neo.network.PacketDistributor;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.tools.logic.InteractionHandler;
import slimeknights.tconstruct.tools.network.InteractWithAirPacket;

/**
 * Client side interaction hooks. The chestplate's empty hand interactions join with the armour.
 */
public class ClientInteractionHandler {
  private ClientInteractionHandler() {}

  /** Runs the client start-up of the interaction hooks */
  public static void init() {
    ClientPreAttackCallback.EVENT.register(ClientInteractionHandler::leftClickAir);
  }

  /**
   * Implements the client side of left click interaction for
   * {@link slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook}: a fresh click of
   * the attack key with nothing in reach.
   * @return  False always, so the game goes on with its own swing
   */
  private static boolean leftClickAir(Minecraft minecraft, LocalPlayer player, int clickCount) {
    // clickCount is 0 while the key is only being held
    if (clickCount == 0 || minecraft.hitResult == null || minecraft.hitResult.getType() != HitResult.Type.MISS) {
      return false;
    }
    ItemStack tool = player.getMainHandItem();
    if (!player.isSpectator() && tool.is(TinkerTags.Items.INTERACTABLE_LEFT)) {
      // found an interaction, time to notify the server and run logic for the client
      InteractionHand hand = InteractionHand.MAIN_HAND;
      PacketDistributor.sendToServer(InteractWithAirPacket.LEFT_CLICK);
      InteractionResult result = InteractionHandler.onLeftClickInteraction(player, tool, hand);
      if (result.consumesAction()) {
        player.itemUsed(hand);
      }
    }
    return false;
  }
}
