package vn.taczdof;

import com.tacz.guns.api.item.IGun;
import net.minecraft.world.item.ItemStack;

/** How far free aim may drift while scoped in: less the more the scope zooms. */
public final class ScopeViewRev22 {
   private ScopeViewRev22() {
   }

   static float smooth(float var0) {
      var0 = Math.max(0.0F, Math.min(1.0F, var0));
      return var0 * var0 * (3.0F - 2.0F * var0);
   }

   static float soft(float var0, float var1) {
      return (float)(var1 * Math.tanh(var0 / var1));
   }

   static float limit(float var0, float var1, float var2, boolean var3) {
      if (!Float.isFinite(var0)) {
         return 0.0F;
      } else if (Float.isFinite(var1) && Float.isFinite(var2) && !(var1 <= 0.0F) && !(var2 <= 1.01F)) {
         float var4 = smooth((var1 - 0.15F) / 0.8F) * smooth((4.0F - 1.01F) / 0.5F);
         float var5 = (float)Math.max(0.42, Math.sqrt(2.0F / Math.max(2.0F, 4.0F)));
         float var6 = (var3 ? 1.65F : 2.8F) * var5;
         return var0 + (soft(var0, var6) - var0) * var4;
      } else {
         return var0;
      }
   }

   /** The gun's zoom while aiming (TaCZ's own; the scroll zoom is the pack's ad_zoom, not this). */
   public static float zoom(IGun var0, ItemStack var1, float var2) {
      if (var2 <= 0.15F || var0 == null || var1 == null) {
         return 1.0F;
      }
      try {
         return var0.getAimingZoom(var1);
      } catch (RuntimeException | LinkageError var5) {
         return 1.0F;
      }
   }
}
