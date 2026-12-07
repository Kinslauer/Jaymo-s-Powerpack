package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;
import vn.taczdof.GameBalanceRev7;

public final class FeedProfiles {
   private static final Map<String, String> LOADERS = new HashMap<>();
   private static final Set<String> FIXED = new HashSet<>();

   public static String loader(Identifier var0) {
      return var0 == null ? null : LOADERS.get(var0.toString());
   }

   public static boolean cylinder(Identifier var0) {
      return loader(var0) != null;
   }

   public static boolean cylinderId(String var0) {
      return var0 != null && LOADERS.containsKey(var0);
   }

   public static boolean revolver(Identifier var0) {
      return cylinder(var0) || var0 != null && Set.of("tacz:taurus943", "cib:686", "suffuse:m1895").contains(var0.toString());
   }

   public static boolean revolver(IGun var0, ItemStack var1) {
      return var0 != null && revolver(var0.getGunId(var1));
   }

   public static boolean fixed(Identifier var0) {
      return var0 != null && FIXED.contains(var0.toString());
   }

   public static boolean clip(Identifier var0, GunData var1) {
      if (var0 != null && var1 != null && var0.toString().matches("(?:cib:type38|tacz:kar98)")) {
         return true;
      } else if (var1 != null && var1.getBolt() == Bolt.MANUAL_ACTION) {
         Map var2 = var1.getScriptParam();
         return var0 != null && var0.toString().matches("(?:cib:type38|tacz:kar98)")
            || var2 != null && var2.get("clip_load") instanceof Number && var2.get("clip_load_feed") instanceof Number;
      } else {
         return false;
      }
   }

   public static int clipCapacity(Identifier var0, GunData var1) {
      if (!clip(var0, var1)) {
         return 0;
      }

      int var2 = var1.getAmmoAmount();
      return var2 >= 1 && var2 < 4096 ? var2 + 1 : 0;
   }

   public static int clipCapacity(MagData var0) {
      try {
         CommonGunIndex var1 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var0.gun()).orElse(null);
         int var2 = var1 == null ? 0 : clipCapacity(var0.gun(), var1.getGunData());
         return var2 > 0 ? var2 : var0.capacity();
      } catch (RuntimeException | LinkageError var3) {
         return var0.capacity();
      }
   }

   public static MagData clipInfo(ItemStack var0, IGun var1, CommonGunIndex var2) {
      if (!ExtrasRev104.magazine()) {
         return null;
      } else if (var1 != null && var2 != null) {
         Identifier var3 = var1.getGunId(var0);
         GunData var4 = var2.getGunData();
         int var5 = clipCapacity(var3, var4);
         return var5 > 0 && var4.getAmmoId() != null ? new MagData(var3, var4.getAmmoId(), var1.getGunDisplayId(var0), var5, -1, 0) : null;
      } else {
         return null;
      }
   }

   public static MagData normalize(MagData var0) {
      if (var0 == null) {
         return null;
      }

      if (var0.isClip()) {
         int var1 = clipCapacity(var0);
         if (var1 != var0.capacity()) {
            return new MagData(var0.gun(), var0.ammo(), var0.display(), var1, -1, var0.rounds());
         }
      }

      return var0.rounds() == 0 && var0.gun().toString().matches("(?:cib:type38|tacz:kar98)") && !var0.isClip()
         ? new MagData(var0.gun(), var0.ammo(), var0.display(), 5, -1, 0)
         : var0;
   }

   public static String itemName(MagData var0, String var1) {
      if (var0.isClip()) {
         String var2 = var1.endsWith(" Loading Clip (Empty)") ? var1.substring(0, var1.length() - " Loading Clip (Empty)".length()) : var0.ammo().getPath();
         return clipCapacity(var0) + " Round " + var2 + " Clip";
      } else {
         return cylinder(var0.gun()) ? var1.replace("Magazine", "Cylinder") : var1;
      }
   }

   public static boolean single(boolean var0, Identifier var1) {
      if (ShotgunFeedRev17.detachable(var1)) {
         return false;
      } else {
         return GameBalanceRev7.manualGun(var1) ? false : revolver(var1) && !cylinder(var1) || var0;
      }
   }

   static {
      LOADERS.put("tacz:rhino357", "speed_loader");
      LOADERS.put("tacz:taurus500", "loader");
      LOADERS.put("cib:r8", "bone28");
      LOADERS.put("suffuse:python", "mag_standard");
      LOADERS.put("daffas_arsenal:taurus", "soeedloader");
      LOADERS.put("daffas_arsenal:taurus2", "soeedloader");
      FIXED.add("tacz:taurus943");
      FIXED.add("cib:type38");
      FIXED.add("suffuse:m1895");
      FIXED.add("cib:686");
      FIXED.add("rfp:reapr");
      FIXED.add("k16:k16");
      LOADERS.put("classicr:colt_python", "newcylinder");
   }
}
