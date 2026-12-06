package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.luaj.vm2.LuaClosure;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Prototype;
import vn.taczdof.ExtrasRev104;

public final class MagazineCompatibility {
   private static final String STOCK = "tacz:xmag_reload_logic";
   private static final Set<String> FIXED = Set.of("tacz:db_long");
   private static final Map<CommonGunIndex, Boolean> ALIASES = Collections.synchronizedMap(new WeakHashMap<>());
   private static final Set<String> SEEN = Collections.synchronizedSet(new HashSet<>());

   public static boolean fixed(Identifier var0, CommonGunIndex var1) {
      return var0 != null && (FIXED.contains(var0.toString()) || FeedProfiles.fixed(var0));
   }

   public static boolean exchangeSupported(CommonGunIndex var0) {
      try {
         if (var0 != null && var0.getGunData() != null) {
            Identifier var1 = var0.getGunData().getScript();
            if (var1 != null && !"tacz:xmag_reload_logic".equals(var1.toString())) {
               Boolean var2 = ALIASES.get(var0);
               if (var2 != null) {
                  return var2;
               }

               CommonGunIndex var3 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(Identifier.parse("tacz:ak47")).orElse(null);
               if (var3 != null && var3.getGunData() != null && "tacz:xmag_reload_logic".equals(String.valueOf(var3.getGunData().getScript()))) {
                  LuaTable var4 = var0.getScript();
                  LuaTable var5 = var3.getScript();
                  if (var4 != null && var5 != null) {
                     boolean var6 = sameReload(var4, var5);
                     ALIASES.put(var0, var6);
                     return var6;
                  } else {
                     return false;
                  }
               } else {
                  return false;
               }
            } else {
               return true;
            }
         } else {
            return false;
         }
      } catch (RuntimeException | LinkageError var7) {
         return false;
      }
   }

   public static boolean sameReload(LuaTable var0, LuaTable var1) {
      if (var0 != null && var1 != null) {
         try {
            LuaValue var2 = var0.rawget(LuaValue.valueOf("tick_reload"));
            LuaValue var3 = var1.rawget(LuaValue.valueOf("tick_reload"));
            if (var2.isclosure() && var3.isclosure()) {
               int[] var4 = new int[]{4096};
               return sameValue(var2, var3, 0, var4)
                  && sameValue(var0.rawget(LuaValue.valueOf("start_reload")), var1.rawget(LuaValue.valueOf("start_reload")), 0, var4);
            } else {
               return false;
            }
         } catch (RuntimeException | LinkageError var5) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean sameValue(LuaValue var0, LuaValue var1, int var2, int[] var3) {
      if (var0 == var1) {
         return true;
      }

      if (var0 == null || var1 == null || var2 > 24 || --var3[0] < 0 || var0.type() != var1.type()) {
         return false;
      }

      if (!var0.isnil() && !var0.isboolean() && !var0.isnumber() && var0.type() != 4) {
         if (!(var0 instanceof LuaClosure var4 && var1 instanceof LuaClosure var5 && samePrototype(var4.p, var5.p, var2 + 1, var3))) {
            return false;
         } else {
            if (var4.upValues == null || var5.upValues == null) {
               return var4.upValues == var5.upValues;
            }

            if (var4.upValues.length != var5.upValues.length) {
               return false;
            }

            for (int var6 = 0; var6 < var4.upValues.length; var6++) {
               if (var4.upValues[var6] != null && var5.upValues[var6] != null) {
                  if (!sameValue(var4.upValues[var6].getValue(), var5.upValues[var6].getValue(), var2 + 1, var3)) {
                     return false;
                  }
               } else if (var4.upValues[var6] != var5.upValues[var6]) {
                  return false;
               }
            }

            return true;
         }
      } else {
         return var0.raweq(var1);
      }
   }

   private static boolean samePrototype(Prototype var0, Prototype var1, int var2, int[] var3) {
      if (var0 == var1) {
         return true;
      }

      if (var0 == null
         || var1 == null
         || var2 > 24
         || --var3[0] < 0
         || var0.numparams != var1.numparams
         || var0.is_vararg != var1.is_vararg
         || var0.maxstacksize != var1.maxstacksize
         || !Arrays.equals(var0.code, var1.code)) {
         return false;
      }

      if (var0.k.length == var1.k.length && var0.p.length == var1.p.length && var0.upvalues.length == var1.upvalues.length) {
         for (int var4 = 0; var4 < var0.k.length; var4++) {
            if (!sameValue(var0.k[var4], var1.k[var4], var2 + 1, var3)) {
               return false;
            }
         }

         for (int var5 = 0; var5 < var0.p.length; var5++) {
            if (!samePrototype(var0.p[var5], var1.p[var5], var2 + 1, var3)) {
               return false;
            }
         }

         for (int var6 = 0; var6 < var0.upvalues.length; var6++) {
            if (var0.upvalues[var6].idx != var1.upvalues[var6].idx || var0.upvalues[var6].instack != var1.upvalues[var6].instack) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   public static boolean blockDummy(IGun var0, ItemStack var1, LivingEntity var2) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      try {
         return var0.useDummyAmmo(var1) && !(var2 instanceof Player var3 && var3.getAbilities().instabuild);
      } catch (RuntimeException | LinkageError var4) {
         return true;
      }
   }

   public static boolean blockedStack(LivingEntity var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      try {
         if (var1 == null) {
            return false;
         }

         IGun var2 = IGun.getIGunOrNull(var1);
         return var2 != null && blockDummy(var2, var1, var0);
      } catch (RuntimeException | LinkageError var3) {
         return true;
      }
   }

   public static boolean blockedPlayer(Player var0) {
      return !ExtrasRev104.magazine() ? false : var0 == null || blockedStack(var0, var0.getMainHandItem());
   }

   public static List<Integer> emptySlots() {
      return List.of();
   }

   public static Boolean blockedOverride(ItemStack var0) {
      if (!ExtrasRev104.magazine()) {
         return null;
      } else {
         return MagControls.absent(var0) ? Boolean.FALSE : null;
      }
   }

   public static Integer blockedFeed(LivingEntity var0, ItemStack var1) {
      if (!ExtrasRev104.magazine()) {
         return null;
      } else {
         return MagControls.special(var0, var1) ? 0 : null;
      }
   }

   public static boolean fed(ItemStack var0, int var1) {
      try {
         IGun var2 = IGun.getIGunOrNull(var0);
         return var2 != null && var1 >= 0 && var2.getCurrentAmmoCount(var0) > var1;
      } catch (RuntimeException | LinkageError var3) {
         return false;
      }
   }

   public static void audit() {
      try {
         ALIASES.clear();
         SEEN.clear();
         ArrayList var0 = new ArrayList();
         var0.add("GunID\tType\tAmmoID\tFeed\tScript\tCapacity\tExtended\tMagazine\tExchange\tReason");
         int var1 = 0;
         int var2 = 0;
         int var3 = 0;
         ArrayList<Entry<Identifier, CommonGunIndex>> var4 = new ArrayList<>(TimelessAPI.getAllCommonGunIndex());
         var4.sort(Comparator.comparing(var0x -> var0x.getKey().toString()));

         for (Entry var6 : var4) {
            var1++;

            try {
               CommonGunIndex var7 = (CommonGunIndex)var6.getValue();
               GunData var8 = var7.getGunData();
               boolean var9 = MagData.supported((Identifier)var6.getKey(), var7);
               boolean var10 = var9 && exchangeSupported(var7);
               if (var9) {
                  var2++;
               }

               if (var10) {
                  var3++;
               }

               String var11 = var9
                  ? (var10 ? "supported" : "custom reload not equivalent to stock; native reload + completion ejection only")
                  : (
                     fixed((Identifier)var6.getKey(), var7)
                        ? "fixed feed (stock model)"
                        : (
                           var8.getReloadData() == null
                              ? "no reload data"
                              : (
                                 var8.getReloadData().getType() != FeedType.MAGAZINE
                                    ? "non-magazine feed"
                                    : (
                                       var8.getReloadData().isInfinite()
                                          ? "infinite feed"
                                          : (
                                             var8.getAmmoAmount() <= 1
                                                ? "single capacity"
                                                : (var8.getAmmoId() == null ? "missing ammo id" : "fixed-feed script or launcher")
                                          )
                                    )
                              )
                        )
                  );
               var0.add(
                  var6.getKey()
                     + "\t"
                     + var7.getType()
                     + "\t"
                     + var8.getAmmoId()
                     + "\t"
                     + (var8.getReloadData() == null ? "null" : var8.getReloadData().getType())
                     + "\t"
                     + var8.getScript()
                     + "\t"
                     + var8.getAmmoAmount()
                     + "\t"
                     + Arrays.toString(var8.getExtendedMagAmmoAmount())
                     + "\t"
                     + var9
                     + "\t"
                     + var10
                     + "\t"
                     + var11
               );
            } catch (RuntimeException | LinkageError var12) {
               var0.add(var6.getKey() + "\tERROR\t" + var12.getClass().getSimpleName());
            }
         }

         Path var14 = Path.of("logs", "tacz-overhaul-magazine-audit.tsv");
         Files.createDirectories(var14.getParent());
         Files.write(var14, var0);
         System.out.println("[TaCZ Overhaul] Magazine audit: guns=" + var1 + " magazine=" + var2 + " exchange=" + var3 + "; " + var14);
      } catch (Exception | LinkageError var13) {
         System.err.println("[TaCZ Overhaul] Magazine audit skipped: " + var13);
      }
   }

   public static void trace(LivingEntity var0, ItemStack var1) {
      try {
         if (!(var0 instanceof Player var2)) {
            return;
         }

         IGun var3 = IGun.getIGunOrNull(var1);
         if (var3 == null) {
            return;
         }

         Identifier var4 = var3.getGunId(var1);
         CommonGunIndex var5 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var4).orElse(null);
         if (var5 == null) {
            return;
         }

         GunData var6 = var5.getGunData();
         boolean var7 = MagData.supported(var4, var5);
         boolean var8 = var7 && exchangeSupported(var5);
         boolean var9 = var3.useDummyAmmo(var1);
         boolean var10 = var3.useInventoryAmmo(var1);
         int var11 = AttachmentDataUtils.getAmmoCountWithAttachment(var1, var6);
         int var12 = AttachmentDataUtils.getMagExtendLevel(var1, var6);
         String var13 = var4
            + " magazine="
            + var7
            + " exchange="
            + var8
            + " dummy="
            + var9
            + " inventoryAmmo="
            + var10
            + " creative="
            + var2.getAbilities().instabuild
            + " variant="
            + var12
            + " capacity="
            + var11
            + " script="
            + var6.getScript();
         if (SEEN.size() < 2048 && SEEN.add(var13)) {
            System.out.println("[TaCZ Overhaul] Magazine reload check: " + var13);
         }
      } catch (RuntimeException | LinkageError var14) {
      }
   }
}
