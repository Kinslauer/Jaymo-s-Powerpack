package vn.persistentballistics;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class CrackVisuals {
   private static final int MAX_VISIBLE_CRACKS = 64;
   private static final Map<ServerLevel, LinkedHashMap<Long, Integer>> ACTIVE = new WeakHashMap<>();

   private CrackVisuals() {
   }

   private static int marker(long var0) {
      int var2 = (int)(var0 ^ var0 >>> 32);
      return var2 == Integer.MIN_VALUE ? -2147483647 : -1 - Math.abs(var2);
   }

   public static void update(ServerLevel var0, int var1, BlockPos var2, int var3) {
      long var4 = var2.asLong();
      LinkedHashMap var6 = ACTIVE.get(var0);
      if (var3 < 0) {
         if (var6 != null && var6.remove(var4) != null) {
            var0.destroyBlockProgress(var1, var2, -1);
         }
      } else {
         if (var6 == null) {
            var6 = new LinkedHashMap(65, 0.75F, true);
            ACTIVE.put(var0, var6);
         }

         Integer var7 = (Integer)var6.get(var4);
         if (var7 == null || var7 != var3) {
            if (var7 == null && var6.size() >= 64) {
               Iterator var8 = var6.entrySet().iterator();
               if (var8.hasNext()) {
                  long var9 = (Long)((Entry)var8.next()).getKey();
                  var8.remove();
                  var0.destroyBlockProgress(marker(var9), BlockPos.of(var9), -1);
               }
            }

            var6.put(var4, var3);
            var0.destroyBlockProgress(var1, var2, var3);
         }
      }
   }

   public static void replay(ServerLevel var0, int var1, BlockPos var2, int var3) {
      if (var3 >= 0) {
         long var4 = var2.asLong();
         LinkedHashMap var6 = ACTIVE.get(var0);
         if (var6 == null) {
            var6 = new LinkedHashMap(65, 0.75F, true);
            ACTIVE.put(var0, var6);
         }

         Integer var7 = (Integer)var6.get(var4);
         if (var7 == null) {
            if (var6.size() >= 64) {
               return;
            }

            var6.put(var4, var3);
         } else if (var7 != var3) {
            var6.put(var4, var3);
         }

         var0.destroyBlockProgress(var1, var2, var3);
      }
   }
}
