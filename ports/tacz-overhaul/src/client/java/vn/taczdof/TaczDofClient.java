package vn.taczdof;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import vn.taczdof.limb.GunJamClientRev173;
import vn.taczdof.limb.MagCheckClient;
import vn.taczdof.limb.WeaponConditionRev172;
import vn.taczdof.mag.MagControlClient;
import vn.taczdof.mag.MagCreativeLoad;
import vn.taczdof.limb.JamsClient;
import vn.taczdof.mag.MagazineClient;
import vn.taczdof.port.GunFired;

/** TaCZ Overhaul's client side: casings, magazine items and picker, jams and unjamming, condition tooltips. */
public final class TaczDofClient implements ClientModInitializer {
   @Override
   public void onInitializeClient() {
      MagazineClient.register();
      MagControlClient.register();
      MagCreativeLoad.register();
      GroundCasings.register();
      JamsClient.register();
      ClientTickEvents.END_CLIENT_TICK.register(client -> {
         GunFired.drainClient();
         JamsClient.tick(client);
         LocalPlayer player = client.player;
         if (player != null) {
            WeaponConditionRev172.clientCondition(player);
            GunJamClientRev173.tick(player);
            MagCheckClient.tick(player);
         }
      });
      ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> WeaponConditionRev172.tooltip(stack, lines));
      HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.fromNamespaceAndPath(TaczDofMod.ID, "magazine_check"),
         (graphics, delta) -> MagCheckClient.render(graphics));
   }
}
