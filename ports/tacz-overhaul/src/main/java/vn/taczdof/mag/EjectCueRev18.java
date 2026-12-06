package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.util.AttachmentDataUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class EjectCueRev18 {
   private static final Map<String, Long> CUES = load();

   private static Map<String, Long> load() {
      HashMap var0 = new HashMap();

      try (InputStream var1 = EjectCueRev18.class.getResourceAsStream("/assets/taczoverhaul/eject_cues_rev18.tsv")) {
         if (var1 == null) {
            return var0;
         }

         String var3;
         try (BufferedReader var2 = new BufferedReader(new InputStreamReader(var1, StandardCharsets.UTF_8))) {
            while ((var3 = var2.readLine()) != null) {
               String[] var4 = var3.split("\t");
               if (var4.length >= 3) {
                  double var5 = Double.parseDouble(var4[2]);
                  if (Double.isFinite(var5) && var5 > 0.0 && var5 < 30.0) {
                     var0.put(var4[0] + "/" + var4[1], Math.round(var5 * 1000.0));
                  }
               }
            }
         }
      } catch (IOException | RuntimeException var11) {
         System.err.println("[TaCZ Overhaul][EJECT_REV18] cue table: " + var11);
      }

      return Map.copyOf(var0);
   }

   public static long choose(double var0, ItemStack var2) {
      long var3 = NativeMagazines.ejectTime(var0);
      if (Double.isFinite(var0) && !(var0 <= 0.0)) {
         try {
            IGun var5 = IGun.getIGunOrNull(var2);
            if (var5 == null) {
               return var3;
            }

            Identifier var6 = var5.getGunId(var2);
            CommonGunIndex var7 = (CommonGunIndex)TimelessAPI.getCommonGunIndex(var6).orElse(null);
            if (var7 == null) {
               return var3;
            }

            int var8 = AttachmentDataUtils.getMagExtendLevel(var2, var7.getGunData());
            Long var9 = CUES.get(var5.getGunDisplayId(var2) + "/" + var8);
            if (var9 == null) {
               var9 = CUES.get(var6 + "/" + var8);
            }

            if (var9 == null) {
               return var3;
            }

            long var10 = Math.max(50L, Math.round(var0 * 1000.0) - 50L);
            return Math.max(50L, Math.min(var9, var10));
         } catch (RuntimeException | LinkageError var12) {
            return var3;
         }
      } else {
         return var3;
      }
   }
}
