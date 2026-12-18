package vn.taczdof.extras;

import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.sound.SoundManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * The extras' "broadcast first-person gun sounds" for reloads: once a reload starts, players within 24 blocks hear it
 * (the empty or the tactical reload sound). Called from {@code ReloadEscrowRev16Mixin}, which owns the redirect on
 * {@code startReload}; this used to be a redirect of its own that lost to that one and never ran.
 */
public final class ReloadBroadcast {
   private ReloadBroadcast() {
   }

   /** Whether the gun is empty before the reload (no rounds and none in the barrel), read before it starts. */
   public static boolean empty(AbstractGunItem gun, ItemStack stack) {
      return gun.getCurrentAmmoCount(stack) <= 0 && !gun.hasBulletInBarrel(stack);
   }

   public static void started(AbstractGunItem gun, ItemStack stack, LivingEntity shooter, boolean empty) {
      if (!ExtraOptions.active() || !ExtraOptions.enabled("broadcastFirstPersonGunSounds")) {
         return;
      }

      try {
         SoundManager.sendSoundToNearby(shooter, 24, gun.getGunId(stack), gun.getGunDisplayId(stack), empty ? "reload_empty" : "reload_tactical", 1.0F, 1.0F);
      } catch (RuntimeException e) {
         System.err.println("[TaCZ Overhaul] broadcast failed: " + e);
      }
   }
}
