package vn.taczdof;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.util.Locale;
import org.lwjgl.opengl.GL11;

public final class ScopeDepthRev196 {
   private static final DoubleBuffer RANGE = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asDoubleBuffer();

   private ScopeDepthRev196() {
   }

   public static boolean markPack(String var0) {
      if (var0 == null) {
         return false;
      }

      String var1 = var0.toLowerCase(Locale.ROOT);
      return var1.contains("warfield_2.7") || var1.contains("warfield_2.8");
   }

   public static void draw(int var0, int var1, int var2) {
      if (markPack(DynamicShaderCompat.warfieldPackRev193()) && GL11.glIsEnabled(2960) && GL11.glGetInteger(3414) > 0) {
         boolean var3 = GL11.glIsEnabled(2929);
         boolean var4 = GL11.glGetBoolean(2930);
         int var5 = GL11.glGetInteger(2932);
         RANGE.clear();
         GL11.glGetDoublev(2928, RANGE);
         double var6 = RANGE.get(0);
         double var8 = RANGE.get(1);

         try {
            GL11.glEnable(2929);
            GL11.glDepthMask(true);
            GL11.glDepthFunc(519);
            GL11.glDepthRange(0.625, 0.625);
            GL11.glDrawArrays(var0, var1, var2);
         } finally {
            GL11.glDepthRange(var6, var8);
            GL11.glDepthFunc(var5);
            GL11.glDepthMask(var4);
            if (!var3) {
               GL11.glDisable(2929);
            }
         }
      } else {
         GL11.glDrawArrays(var0, var1, var2);
      }
   }
}
