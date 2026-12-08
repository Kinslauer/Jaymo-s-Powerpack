package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import java.util.Locale;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import vn.taczdof.ExtrasRev104;
import vn.taczdof.LauncherFilter;

public record MagData(Identifier gun, Identifier ammo, Identifier display, int capacity, int variant, int rounds) {
   public static boolean supported(Identifier var0, CommonGunIndex var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      } else if (MagazineCompatibility.fixed(var0, var1)) {
         return false;
      } else if (var1 != null && var1.getGunData() != null) {
         GunData var2 = var1.getGunData();
         return fixedFeed(var2)
            ? false
            : var2.getReloadData() != null
               && var2.getReloadData().getType() == FeedType.MAGAZINE
               && !var2.getReloadData().isInfinite()
               && var2.getAmmoAmount() > 1
               && var2.getAmmoId() != null
               && !LauncherFilter.classify(var1.getType(), var0.toString(), var2.getAmmoId().toString());
      } else {
         return false;
      }
   }

   private static boolean fixedFeed(GunData var0) {
      Identifier var1 = var0.getScript();
      String var2 = var1 == null ? "" : var1.getPath().toLowerCase(Locale.ROOT);
      if (var2.equals("m870_gun_logic")
         || var2.equals("m870_unload_gun_logic")
         || var2.equals("m1014_gun_logic")
         || var2.equals("spas_12_gun_logic")
         || var2.equals("db_short_gun_logic")
         || var2.equals("m1866_gun_logic")
         || var2.equals("kar98_gun_logic")
         || var2.equals("taurus943_gun_logic")) {
         return true;
      } else if (!var2.contains("tube_reload") && !var2.contains("tube_feed") && !var2.contains("shell_by_shell") && !var2.contains("single_shell_reload")) {
         Map var3 = var0.getScriptParam();
         return var0.getBolt() == Bolt.MANUAL_ACTION && var3 != null && var3.get("clip_load") instanceof Number && var3.get("clip_load_feed") instanceof Number
            ? true
            : var3 != null
               && var3.containsKey("loop_feed")
               && (var3.containsKey("intro_empty_feed") || var3.containsKey("intro"))
               && !var3.containsKey("empty_xmag_1_feed");
      } else {
         return true;
      }
   }

   public boolean isClip() {
      return this.variant == -1;
   }

   public static int cap(GunData var0, int var1) {
      if (var1 == 0) {
         return var0.getAmmoAmount();
      }

      int[] var2 = var0.getExtendedMagAmmoAmount();
      return var2 != null && var1 > 0 && var1 <= var2.length ? var2[var1 - 1] : 0;
   }

   public static MagData read(ItemStack var0) {
      if (var0.getItem() instanceof NativeMagazineItem && var0.getCount() == 1) {
         CustomData custom = var0.get(DataComponents.CUSTOM_DATA);
         CompoundTag var1 = custom == null ? null : custom.copyTag();
         if (var1 == null) {
            return FeedProfiles.normalize(null);
         }

         MagData var10000;
         try {
            Identifier var2 = Identifier.parse(var1.getStringOr("GunId", ""));
            Identifier var3 = Identifier.parse(var1.getStringOr("AmmoId", ""));
            String var4 = var1.getStringOr("DisplayId", "");
            Identifier var5 = var4.isEmpty() ? null : Identifier.parse(var4);
            int var6 = var1.getIntOr("Capacity", -1);
            int var7 = var1.getIntOr("Variant", -1);
            int var8 = var1.getIntOr("Rounds", -1);
            if (var6 < 1 || var6 > 4096 || var7 < -1 || var7 > 32 || var8 < 0 || var8 > var6 || false && var8 != 0) {
               return FeedProfiles.normalize(null);
            }

            var10000 = new MagData(var2, var3, var5, var6, var7, var8);
         } catch (RuntimeException var9) {
            return FeedProfiles.normalize(null);
         }

         return FeedProfiles.normalize(var10000);
      } else {
         return FeedProfiles.normalize(null);
      }
   }

   public boolean valid() {
      if (this.isClip()) {
         return ClipReload.validClip(this);
      }

      CommonGunIndex var1 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(this.gun).orElse(null);
      return supported(this.gun, var1) && this.ammo.equals(var1.getGunData().getAmmoId()) && this.capacity == cap(var1.getGunData(), this.variant);
   }

   /**
    * A standard magazine for the TaCZ gun {@code gunId} holding up to {@code rounds} of its ammo, or an empty stack if
    * that gun doesn't take Overhaul magazines (or the magazine system is off). Jaymo's Powers calls this by reflection
    * for the magazines the future's dead drop.
    */
   public static ItemStack loot(String gunId, int rounds) {
      Identifier gun = Identifier.tryParse(gunId);
      CommonGunIndex index = gun == null ? null : (CommonGunIndex)TimelessAPI.getCommonGunIndex(gun).orElse(null);
      if (gun == null || index == null || !supported(gun, index)) {
         return ItemStack.EMPTY;
      }
      GunData data = index.getGunData();
      int capacity = cap(data, 0);
      MagData mag = new MagData(gun, data.getAmmoId(), null, capacity, 0, Math.max(0, Math.min(rounds, capacity)));
      return mag.valid() ? mag.stack() : ItemStack.EMPTY;
   }

   public ItemStack stack() {
      ItemStack var1 = new ItemStack((ItemLike)NativeMagazines.ITEM);
      CompoundTag var2 = new CompoundTag();
      var2.putString("GunId", this.gun.toString());
      var2.putString("AmmoId", this.ammo.toString());
      if (this.display != null) {
         var2.putString("DisplayId", this.display.toString());
      }

      var2.putInt("Capacity", this.capacity);
      var2.putInt("Variant", this.variant);
      var2.putInt("Rounds", this.rounds);
      var1.set(DataComponents.CUSTOM_DATA, CustomData.of(var2));
      return var1;
   }

   public String name() {
      String var1 = this.ammo.getPath();

      var1 = switch (var1) {
         case "308" -> ".308";
         case "45acp" -> ".45 ACP";
         case "50ae" -> ".50 AE";
         case "50bmg" -> ".50 BMG";
         case "300blk" -> ".300 BLK";
         case "338" -> ".338";
         case "357mag" -> ".357 Mag";
         case "500mag" -> ".500 Mag";
         case "12g" -> "12 Gauge";
         case "22wmr" -> ".22 WMR";
         default -> var1.replaceFirst("^([5-9])([0-9]{2})(?=x)", "$1.$2")
            .replaceFirst("^([4-9])([0-9])(?=x)", "$1.$2")
            .replaceFirst("^(12)(7)(?=x)", "$1.$2")
            .replace('_', ' ');
      };
      return this.isClip()
         ? FeedProfiles.itemName(this, var1 + " Loading Clip (Empty)")
         : FeedProfiles.itemName(this, this.capacity + " Round " + var1 + " Magazine" + (this.variant > 0 ? " (Extended " + this.variant + ")" : ""));
   }

   public static void rounds(ItemStack var0, int var1) {
      ClipReload.normalizeWrite(var0);
      CustomData.update(DataComponents.CUSTOM_DATA, var0, tag -> tag.putInt("Rounds", var1));
   }

   public static int clipFillStep1511(MagData var0, ItemStack var1) {
      return var0.isClip() ? Math.min(var0.capacity() - var0.rounds(), var1.getCount()) : 1;
   }

   public static void traceClipFill1511(MagData var0, int var1) {
      if (var0.isClip()) {
         System.out.println("[TaCZ Overhaul][CLIP_FILL] transferred=".concat(String.valueOf(var1)));
      }
   }
}
