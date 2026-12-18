package vn.taczdof.limb;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.player.LocalPlayer;

/**
 * R on a jammed gun clears the jam instead of reloading (Andy's gun jam picks, 2026-12-18; the rules are {@link Jams}'s):
 * the press goes to the server, which takes the kind's time and clears it if the gun is still in hand.
 */
public final class JamsClient {
   /** Presses closer together than this (ticks) are one press. */
   static final int REPEAT = 10;
   private static long lastSent = Long.MIN_VALUE;

   private JamsClient() {
   }

   /** {@code player} pressed reload: answers true (TaCZ's reload called off) if the gun in hand is jammed. */
   public static boolean reloadPressed(LocalPlayer player) {
      if (Jams.kind(player.getMainHandItem()) == Jams.NONE) {
         return false;
      }
      long now = player.level().getGameTime();
      if (now - lastSent >= REPEAT || now < lastSent) {
         lastSent = now;
         ClientPlayNetworking.send(new Jams.ClearJam());
      }
      return true;
   }
}
