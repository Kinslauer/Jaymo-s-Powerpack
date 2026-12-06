package vn.taczdof.limb;

import com.tacz.guns.api.client.animation.AnimationController;
import java.util.Locale;
import net.minecraft.world.item.ItemStack;

public final class NativeUnjam192 {
   public static String select(Object var0, String var1, ItemStack var2, Object var3, Object var4) {
      if (var2 != null && var0 == var3 && var4 == null && var1 != null && var1.toLowerCase(Locale.ROOT).contains("inspect")) {
         try {
            if (GunJamRev173.jammed(var2) && GunJamRev173.id(var2).startsWith("tacz:") && ((AnimationController)var0).containPrototype("unjam")) {
               return "unjam";
            }
         } catch (RuntimeException | LinkageError var6) {
         }

         return var1;
      } else {
         return var1;
      }
   }

   public static boolean matches(String var0, Object var1) {
      return var0 != null && (var0.contains("inspect") || var0.contains("unjam"));
   }
}
