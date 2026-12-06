package vn.taczdof;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.tacz.guns.api.item.IGun;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

public final class LowOpticsRev59 {
   private static boolean low;
   private static boolean sightPass;

   public static void reset() {
      low = false;
      sightPass = false;
      VariableLensRev84.reset();
   }

   public static void capture(
      RenderTarget var0, boolean var1, float var2, float var3, float var4, IGun var5, ItemStack var6, float var7, float var8, boolean var9
   ) {
      reset();
      if (var9 && var5 != null && var6 != null && Float.isFinite(var8) && var8 >= 0.99F && var8 <= 1.55F && var7 > 5.0E-5F) {
         String var10 = ScopeEligibility.scopeName(var5, var6);
         low = !var10.isBlank() && !ThermalScopeNames.isSpecial(var10);
         VariableLensRev84.capture(var5, var6, low);
      }

      if (low) {
         NativeLensPip.beginFrame(var0, true, var1 ? var2 : 1.0F, var1 ? var3 : var7, 0.0F);
      } else {
         NativeLensPip.beginFrame(var0, var1, var2, var3, var4);
      }
   }

   public static boolean low() {
      return low;
   }

   public static void drawSight(Object var0, Object var1, Object var2) {
      if (low
         && var2 instanceof Enum var3
         && var3.name().startsWith("FIRST_PERSON")
         && NativeLensPip.canDrawSnapshot()
         && GL11.glIsEnabled(2960)
         && !DynamicShaderCompat.shadow()) {
         ScopeAimRev20.captureSight(var0, var1, var2, false);
         sightPass = true;

         try {
            PipDrawBridge.render();
         } finally {
            sightPass = false;
         }
      }
   }

   public static void stencil(int var0, int var1, int var2) {
      if (sightPass) {
         GL11.glStencilFunc(517, 0, 255);
      } else {
         GL11.glStencilFunc(var0, var1, var2);
      }
   }

   public static void uniform(int var0) {
      int var1 = GL20.glGetUniformLocation(var0, "LowOptics");
      if (var1 >= 0) {
         GL20.glUniform1i(var1, VariableLensRev84.suppress(low) ? 1 : 0);
      }
   }
}
