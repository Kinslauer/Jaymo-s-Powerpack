package vn.taczdof;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentVariantIndex;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class VariableLensRev84 {
   private static boolean variable;

   public static void reset() {
      variable = false;
   }

   public static boolean isVariable(float[] var0, boolean var1) {
      if (var0 == null) {
         return false;
      }

      float var2 = Float.POSITIVE_INFINITY;
      float var3 = 0.0F;

      for (float var7 : var0) {
         if (Float.isFinite(var7) && var7 >= 0.99F) {
            var2 = Math.min(var2, var7);
            var3 = Math.max(var3, var7);
         }
      }

      return var2 <= 1.55F && var3 - var2 >= 0.05F && (var1 || var3 > 1.55F);
   }

   public static void capture(IGun var0, ItemStack var1, boolean var2) {
      variable = false;
      if (var2 && var0 != null && var1 != null) {
         try {
            Identifier var3 = var0.getAttachmentId(var1, AttachmentType.SCOPE);
            boolean var4 = var3 != null
               && !DefaultAssets.isEmptyAttachmentId(var3)
               && !var3.toString().endsWith(":empty")
               && !var3.toString().endsWith(":empty_attachment");
            if (var4) {
               ClientAttachmentVariantIndex var5 = (ClientAttachmentVariantIndex)TimelessAPI.getClientAttachmentVariantIndex(
                     var0.getAttachment(var1, AttachmentType.SCOPE)
                  )
                  .orElse(null);
               if (var5 != null) {
                  variable = isVariable(var5.getZoom(), var5.isScope());
                  return;
               }
            } else {
               var3 = var0.getBuiltInAttachmentId(var1, AttachmentType.SCOPE);
            }

            if (var3 != null) {
               ClientAttachmentIndex var7 = (ClientAttachmentIndex)TimelessAPI.getClientAttachmentIndex(var3).orElse(null);
               if (var7 != null) {
                  variable = isVariable(var7.getZoom(), var7.isScope());
               }
            }
         } catch (RuntimeException | LinkageError var6) {
            variable = false;
         }
      }
   }

   public static boolean suppress(boolean var0) {
      return var0 && !variable;
   }
}
