package vn.taczdof;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.ViewportEvent.ComputeFov;

public final class ScopeEligibility {
   private ScopeEligibility() {
   }

   private static boolean validScope(Identifier var0) {
      if (var0 == null) {
         return false;
      }

      if (DefaultAssets.isEmptyAttachmentId(var0)) {
         return false;
      }

      String var1 = var0.toString();
      return !var1.isBlank()
         && !var1.equals("tacz:empty")
         && !var1.equals("minecraft:empty")
         && !var1.endsWith(":empty")
         && !var1.endsWith(":empty_attachment");
   }

   static String scopeName(IGun var0, ItemStack var1) {
      if (var0 != null && var1 != null) {
         try {
            Identifier var2 = var0.getAttachmentId(var1, AttachmentType.SCOPE);
            if (validScope(var2)) {
               return var2.toString().toLowerCase(Locale.ROOT);
            }

            var2 = var0.getBuiltInAttachmentId(var1, AttachmentType.SCOPE);
            if (validScope(var2)) {
               return var2.toString().toLowerCase(Locale.ROOT);
            }
         } catch (Throwable var3) {
         }

         return "";
      } else {
         return "";
      }
   }

   private static boolean nativeLensSpecial(String var0) {
      return ThermalScopeNames.isSpecial(var0);
   }

   public static boolean isAimingNow() {
      try {
         Minecraft var0 = Minecraft.getInstance();
         return var0 != null && var0.player != null && IClientPlayerGunOperator.fromLocalPlayer(var0.player).getClientAimingProgress(1.0F) > 5.0E-5F;
      } catch (Throwable var1) {
         return DofClientEvents.lastAim() > 5.0E-5F;
      }
   }

   public static boolean shouldCaptureFov(ComputeFov var0) {
      return var0.usedConfiguredFov();
   }

   public static boolean shouldPreserveOuter(float var0, float var1, IGun var2, ItemStack var3) {
      return isMagnified(var0, var1, var2, var3);
   }

   public static boolean isMagnified(float var0, float var1, IGun var2, ItemStack var3) {
      if (SmoothScrollZoom.stable(var2, var3)) {
         return true;
      }

      if (Float.isFinite(var0) && Float.isFinite(var1) && !(var0 < Math.max(1.01F, var1)) && var2 != null && var3 != null) {
         scopeName(var2, var3);
         if (false) {
            return false;
         }

         try {
            return validScope(var2.getAttachmentId(var3, AttachmentType.SCOPE)) || validScope(var2.getBuiltInAttachmentId(var3, AttachmentType.SCOPE));
         } catch (Throwable var5) {
            return false;
         }
      } else {
         return false;
      }
   }
}
