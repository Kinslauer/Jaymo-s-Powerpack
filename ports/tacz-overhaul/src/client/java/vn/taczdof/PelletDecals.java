package vn.taczdof;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import java.util.Locale;
import net.minecraft.resources.Identifier;

public final class PelletDecals {
   public static float size(String var0, String var1) {
      try {
         if (var1 != null) {
            ClientGunIndex var2 = (ClientGunIndex)TimelessAPI.getClientGunIndex(Identifier.parse(var1)).orElse(null);
            if (var2 != null && var2.getGunData() != null && var2.getGunData().getBulletData() != null) {
               int var3 = var2.getGunData().getBulletData().getBulletAmount();
               if (var3 > 1) {
                  return forCount(var3);
               }

               if (var3 == 1) {
                  return 0.0F;
               }
            }
         }
      } catch (RuntimeException | LinkageError var4) {
      }

      String var5 = var0 == null ? "" : var0.toLowerCase(Locale.ROOT);
      return (var5.contains("buckshot") || var5.contains("birdshot") || var5.contains("pellet") || var5.matches(".*(?:12g|20g|16g|10g)(?:$|[_/-].*)"))
            && !var5.contains("slug")
         ? 0.021F
         : 0.0F;
   }

   public static float apply(float var0, String var1, String var2) {
      float var3 = size(var1, var2);
      return var3 > 0.0F ? var3 : var0;
   }

   static float forCount(int var0) {
      return var0 > 1 ? Math.max(0.014F, Math.min(0.026F, 0.05F / (float)Math.sqrt(var0))) : 0.0F;
   }
}
