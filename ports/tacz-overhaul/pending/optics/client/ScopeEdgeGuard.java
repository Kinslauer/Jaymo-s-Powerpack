package vn.taczdof;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

public final class ScopeEdgeGuard {
   private static int sampler;
   private static boolean reported;
   private static boolean missing;

   private static int depth(int var0) {
      if (var0 <= 0) {
         return 0;
      }

      int var1 = GL11.glGetInteger(36006);

      try {
         GL30.glBindFramebuffer(36009, var0);
         if (GL30.glGetFramebufferAttachmentParameteri(36009, 36096, 36048) != 5890) {
            return 0;
         } else if (GL30.glGetFramebufferAttachmentParameteri(36009, 36096, 36050) != 0) {
            return 0;
         } else if (GL30.glGetFramebufferAttachmentParameteri(36009, 36096, 36051) != 0) {
            return 0;
         } else {
            return GL30.glGetFramebufferAttachmentParameteri(36009, 36096, 36263) != 0 ? 0 : GL30.glGetFramebufferAttachmentParameteri(36009, 36096, 36049);
         }
      } finally {
         GL30.glBindFramebuffer(36009, var1);
      }
   }

   private static boolean format(int var0) {
      return var0 == 33189 || var0 == 33190 || var0 == 33191 || var0 == 36012 || var0 == 35056 || var0 == 36013 || var0 == 6402;
   }

   public static void draw(int var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      int var7 = GL11.glGetInteger(34016);
      int var8 = 0;
      int var9 = 0;
      boolean var10 = false;
      boolean var11 = false;

      try {
         int var12 = depth(var6);
         GL13.glActiveTexture(33985);
         var10 = true;
         var8 = GL11.glGetInteger(32873);
         var9 = GL11.glGetInteger(35097);
         if (var12 > 0 && GL11.glIsTexture(var12)) {
            GL11.glBindTexture(3553, var12);
            int var13 = GL11.glGetTexLevelParameteri(3553, 0, 4099);
            var11 = GL11.glGetInteger(32873) == var12
               && format(var13)
               && GL11.glGetTexLevelParameteri(3553, 0, 4096) == var4
               && GL11.glGetTexLevelParameteri(3553, 0, 4097) == var5;
            if (var11 && (var13 == 35056 || var13 == 36013)) {
               var11 = GL11.glGetTexParameteri(3553, 37098) == 6402;
            }

            if (var11) {
               if (sampler == 0) {
                  sampler = GL33.glGenSamplers();
                  GL33.glSamplerParameteri(sampler, 10241, 9728);
                  GL33.glSamplerParameteri(sampler, 10240, 9728);
                  GL33.glSamplerParameteri(sampler, 10242, 33071);
                  GL33.glSamplerParameteri(sampler, 10243, 33071);
                  GL33.glSamplerParameteri(sampler, 34892, 0);
               }

               var11 = sampler != 0;
               if (var11) {
                  GL33.glBindSampler(1, sampler);
               }
            }
         }
      } catch (Exception | LinkageError var18) {
         var11 = false;
      }

      try {
         GL20.glUniform1i(GL20.glGetUniformLocation(var3, "SceneDepth"), 1);
         GL20.glUniform1i(GL20.glGetUniformLocation(var3, "DepthGuard"), var11 ? 1 : 0);
         if (var11 && !reported) {
            reported = true;
            System.out.println("[TaCZ Overhaul][SCOPE_EDGE] current-frame depth guard active");
         }

         if (!var11 && !missing) {
            missing = true;
            System.out.println("[TaCZ Overhaul][SCOPE_EDGE] no compatible depth attachment; original blur fallback");
         }

         GL13.glActiveTexture(33984);
         GL11.glDrawArrays(var0, var1, var2);
      } finally {
         if (var10) {
            GL13.glActiveTexture(33985);
            GL33.glBindSampler(1, var9);
            GL11.glBindTexture(3553, var8);
         }

         GL13.glActiveTexture(var7);
      }
   }
}
