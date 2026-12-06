package vn.taczdof;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import java.util.Locale;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class ThermalDofBridge {
   private static boolean lastThermalMagnified;

   private ThermalDofBridge() {
   }

   private static boolean valid(Identifier var0) {
      if (var0 == null) {
         return false;
      }

      String var1 = var0.toString();
      return !var1.isBlank()
         && !var1.equals("tacz:empty")
         && !var1.equals("minecraft:empty")
         && !var1.endsWith(":empty")
         && !var1.endsWith(":empty_attachment");
   }

   private static boolean thermalName(String var0) {
      if (!ThermalScopeNames.isSpecial(var0)) {
         return false;
      }

      String var1 = var0.toLowerCase(Locale.ROOT);
      return !var1.contains("nightvision")
         && !var1.contains("night_vision")
         && !var1.contains("night-vision")
         && !var1.contains("nvg")
         && !var1.contains("pvs14")
         && !var1.contains("pvs_14");
   }

   public static boolean isThermal(IGun var0, ItemStack var1) {
      if (var0 != null && var1 != null) {
         try {
            Identifier var2 = var0.getAttachmentId(var1, AttachmentType.SCOPE);
            if (valid(var2)) {
               return thermalName(var2.toString());
            }

            Identifier var3 = var0.getBuiltInAttachmentId(var1, AttachmentType.SCOPE);
            return valid(var3) && thermalName(var3.toString());
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean magnified(float var0, float var1, IGun var2, ItemStack var3) {
      boolean var4 = ScopeEligibility.isMagnified(var0, var1, var2, var3);
      lastThermalMagnified = Float.isFinite(var0) && Float.isFinite(var1) && var0 >= Math.max(1.01F, var1) && isThermal(var2, var3);
      return var4 || lastThermalMagnified;
   }

   public static float syntheticPipBlend(float var0, float var1, float var2) {
      return lastThermalMagnified ? 0.0F : ScopeRev24.blend(var0, var1, var2);
   }

   public static boolean thermalPipRev48() {
      return lastThermalMagnified;
   }
}
