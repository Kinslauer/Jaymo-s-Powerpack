package vn.taczdof.limb;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

final class UnjamClipsRev173 {
   static final Map<String, UnjamClipsRev173.Gun> GUNS = load();

   private static Map<String, UnjamClipsRev173.Gun> load() {
      HashMap var0 = new HashMap();

      try (InputStream var1 = UnjamClipsRev173.class.getResourceAsStream("/assets/taczoverhaul/gun_catalog174.tsv")) {
         if (var1 == null) {
            return Map.of();
         }

         String var3;
         try (BufferedReader var2 = new BufferedReader(new InputStreamReader(var1, StandardCharsets.UTF_8))) {
            while ((var3 = var2.readLine()) != null) {
               String[] var4 = var3.split("\t");
               if (var4.length == 9) {
                  float[] var5 = new float[6];

                  for (int var6 = 0; var6 < 6; var6++) {
                     var5[var6] = Float.parseFloat(var4[var6 + 3]);
                  }

                  var0.put(var4[0], new UnjamClipsRev173.Gun(var4[1].equals("1"), Integer.parseInt(var4[2]), var5));
               }
            }
         }
      } catch (IOException | RuntimeException var11) {
         System.err.println("[TaCZ Overhaul][Rev174] catalog: " + var11);
      }

      return Map.copyOf(var0);
   }

   static boolean contains(String var0) {
      return GUNS.containsKey(var0) && !var0.equals("suffuse:knife");
   }

   static boolean heavy(String var0) {
      UnjamClipsRev173.Gun var1 = GUNS.get(var0);
      return var1 != null && var1.heavy;
   }

   static int repair(String var0) {
      UnjamClipsRev173.Gun var1 = GUNS.get(var0);
      return var1 == null ? 12 : var1.repair;
   }

   record Gun(boolean heavy, int repair, float[] clips) {
   }
}
