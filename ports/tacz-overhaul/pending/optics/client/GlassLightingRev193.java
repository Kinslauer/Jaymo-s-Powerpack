package vn.taczdof;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL20;

public final class GlassLightingRev193 {
   private GlassLightingRev193() {
   }

   public static float dayAt(long var0) {
      double var2 = Math.cos((Math.floorMod(var0, 24000L) / 24000.0 - 0.25) * 2.0 * Math.PI);
      double var4 = Math.max(0.0, Math.min(1.0, (var2 + 0.085) / 0.195));
      return (float)(var4 * var4 * (3.0 - 2.0 * var4));
   }

   public static float day() {
      try {
         Minecraft var0 = Minecraft.getInstance();
         return var0 != null && var0.level != null ? dayAt(var0.level.getDayTime()) : 1.0F;
      } catch (LinkageError | RuntimeException var1) {
         return 1.0F;
      }
   }

   public static boolean markPack(String var0) {
      return ScopeDepthRev196.markPack(var0);
   }

   public static void uniform(int var0) {
      if (var0 > 0) {
         GL20.glUniform1f(GL20.glGetUniformLocation(var0, "GlassDay"), day());
      }
   }

   public static void nativeUniform(int var0) {
      uniform(var0);
      String var1 = DynamicShaderCompat.warfieldPackRev193();
      GL20.glUniform1f(GL20.glGetUniformLocation(var0, "WarfieldLensMask"), markPack(var1) ? 1.0F : 0.0F);
   }
}
