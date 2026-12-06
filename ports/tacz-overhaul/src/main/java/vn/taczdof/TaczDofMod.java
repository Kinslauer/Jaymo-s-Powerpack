package vn.taczdof;

import net.fabricmc.api.ModInitializer;
import vn.persistentballistics.PersistentBallisticsMod;
import vn.taczdof.limb.WeaponConditionRev172;
import vn.taczdof.mag.MagAutoLoad;
import vn.taczdof.mag.MagControls;
import vn.taczdof.mag.MagazineBench;
import vn.taczdof.mag.NativeMagazines;
import vn.taczdof.port.GunFired;

/**
 * TaCZ Overhaul (M1k3hh), ported to Fabric 26.3 for Jaymo's pack, server and common side. What the pack already does its
 * own way stays the pack's (limb health and medicine: Wounds; stamina; ragdolls and corpses: Kitchen; your own body in
 * first person: First-person Model; dropped items: Interactic Renewed), so those parts of the original aren't here.
 * PORT.md lists every part and where it went.
 */
public final class TaczDofMod implements ModInitializer {
   public static final String ID = "taczoverhaul";

   @Override
   public void onInitialize() {
      GunFired.register();
      FreeAimShotRev18.register();
      NativeMagazines.register();
      MagControls.register();
      MagAutoLoad.register();
      MagazineBench.register();
      WeaponConditionRev172.register();
      new PersistentBallisticsMod();
   }
}
