package vn.taczdof.mag;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import vn.taczdof.ExtrasRev104;

/**
 * The original put a Magazines tab on TaCZ's ammo bench and a recipe per magazine there (iron ingots, more for bigger
 * magazines). In the pack TaCZ's benches are uncraftable and the future's gun gear is loot only, never crafted (Andy,
 * 2026-11-17), so no recipes are added: magazines come off the future's dead. What stays is the magazine audit, which
 * learns each gun's magazine family once TaCZ's gun data is loaded (Forge's OnDatapackSyncEvent).
 */
public final class MagazineBench {
   private MagazineBench() {
   }

   public static void register() {
      ServerLifecycleEvents.SERVER_STARTED.register(server -> audit());
      ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> audit());
   }

   private static void audit() {
      if (ExtrasRev104.magazine()) {
         MagazineCompatibility.audit();
      }
   }
}
