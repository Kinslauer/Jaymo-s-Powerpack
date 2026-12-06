package vn.taczdof.mag;

import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;

final class Rev30Hooks {
   static boolean visualReloadLock(boolean var0, ObjectAnimationRunner var1) {
      if (var0 && var1 != null) {
         try {
            ObjectAnimation var2 = var1.getAnimation();
            if (var2 == null) {
               return true;
            } else {
               float var3 = var2.getMaxEndTimeS();
               long var4 = var1.getProgressNs();
               if (Float.isFinite(var3) && !(var3 < 0.5F) && var4 >= 0L) {
                  long var6 = (long)(var3 * 1.0E9);
                  return var4 < var6 - 150000000L;
               } else {
                  return true;
               }
            }
         } catch (RuntimeException | LinkageError var8) {
            return true;
         }
      } else {
         return var0;
      }
   }
}
