package vn.taczdof;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

public final class LensVignetteRev53 {
   private static int framebuffer;
   private static int mask;
   private static int maskProgram;
   private static int width;
   private static int height;
   private static boolean unavailable;
   private static final FloatBuffer BLACK = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private static final IntBuffer VIEW = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asIntBuffer();
   private static final ByteBuffer COLOR = ByteBuffer.allocateDirect(4);
   private static final int DRAW = 36009;
   private static final int STENCIL = 36128;
   private static final int TEX = 3553;

   private static int compile(int var0, String var1) {
      int var2 = GL20.glCreateShader(var0);
      GL20.glShaderSource(var2, var1);
      GL20.glCompileShader(var2);
      if (GL20.glGetShaderi(var2, 35713) == 0) {
         GL20.glDeleteShader(var2);
         throw new IllegalStateException("mask shader compile");
      } else {
         return var2;
      }
   }

   static void prepare(int var0, int var1) {
      if (maskProgram == 0) {
         int var2 = 0;
         int var3 = 0;
         int var4 = 0;

         try {
            var2 = compile(35633, "#version 150\nvoid main(){vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(p*2.-1.,0.,1.);}");
            var3 = compile(35632, "#version 150\nout vec4 fragColor;void main(){fragColor=vec4(1.);}");
            var4 = GL20.glCreateProgram();
            GL20.glAttachShader(var4, var2);
            GL20.glAttachShader(var4, var3);
            GL20.glLinkProgram(var4);
            if (GL20.glGetProgrami(var4, 35714) == 0) {
               throw new IllegalStateException("mask shader link");
            }

            maskProgram = var4;
            var4 = 0;
         } finally {
            if (var2 != 0) {
               GL20.glDeleteShader(var2);
            }

            if (var3 != 0) {
               GL20.glDeleteShader(var3);
            }

            if (var4 != 0) {
               GL20.glDeleteProgram(var4);
            }
         }
      }

      if (framebuffer == 0) {
         framebuffer = GL30.glGenFramebuffers();
      }

      if (mask == 0) {
         mask = GL11.glGenTextures();
      }

      GL11.glBindTexture(3553, mask);
      if (width != var0 || height != var1) {
         GL11.glTexParameteri(3553, 10241, 9987);
         GL11.glTexParameteri(3553, 10240, 9729);
         GL11.glTexParameteri(3553, 10242, 33071);
         GL11.glTexParameteri(3553, 10243, 33071);
         GL11.glTexImage2D(3553, 0, 33321, var0, var1, 0, 6403, 5121, (ByteBuffer)null);
         GL11.glTexParameteri(3553, 33085, PipLifecycleRev152.apertureLevels(var0, var1));
         width = var0;
         height = var1;
      }
   }

   private static boolean capture(int var0, int var1, int var2) {
      if (!unavailable && var1 > 0 && var2 > 0) {
         int var3 = GL11.glGetInteger(36006);
         if (var3 == 0) {
            return false;
         }

         VIEW.clear();
         GL11.glGetIntegerv(2978, VIEW);
         if (VIEW.get(0) == 0 && VIEW.get(1) == 0 && VIEW.get(2) == var1 && VIEW.get(3) == var2) {
            int var4 = GL30.glGetFramebufferAttachmentParameteri(36009, 36128, 36048);
            if (var4 != 5890 && var4 != 36161) {
               return false;
            }

            int var5 = GL30.glGetFramebufferAttachmentParameteri(36009, 36128, 36049);
            if (var5 == 0) {
               return false;
            }

            int var6 = var4 == 5890 ? GL30.glGetFramebufferAttachmentParameteri(36009, 36128, 36050) : 0;
            boolean var7 = GL11.glIsEnabled(3089);
            boolean var8 = GL11.glIsEnabled(3042);
            COLOR.clear();
            GL11.glGetBooleanv(3107, COLOR);
            boolean var9 = false;

            try {
               prepare(var1, var2);
               GL30.glBindFramebuffer(36009, framebuffer);
               GL30.glFramebufferTexture2D(36009, 36064, 3553, mask, 0);
               if (var4 == 36161) {
                  GL30.glFramebufferRenderbuffer(36009, 36128, 36161, var5);
               } else {
                  GL32.glFramebufferTexture(36009, 36128, var5, var6);
               }

               var9 = true;
               GL11.glDrawBuffer(36064);
               if (GL30.glCheckFramebufferStatus(36009) != 36053) {
                  return false;
               }

               GL11.glDisable(3089);
               GL11.glDisable(3042);
               GL11.glColorMask(true, true, true, true);
               BLACK.clear();
               GL30.glClearBufferfv(6144, 0, BLACK);
               GL20.glUseProgram(maskProgram);
               GL11.glDrawArrays(4, 0, 3);
               return true;
            } catch (Throwable var15) {
               unavailable = true;
               System.err.println("[TaCZ Overhaul] Lens mask fallback: " + var15);
               return false;
            } finally {
               if (var9) {
                  if (var4 == 36161) {
                     GL30.glFramebufferRenderbuffer(36009, 36128, 36161, 0);
                  } else {
                     GL32.glFramebufferTexture(36009, 36128, 0, 0);
                  }
               }

               GL30.glBindFramebuffer(36009, var3);
               GL20.glUseProgram(var0);
               GL11.glColorMask(COLOR.get(0) != 0, COLOR.get(1) != 0, COLOR.get(2) != 0, COLOR.get(3) != 0);
               if (var7) {
                  GL11.glEnable(3089);
               } else {
                  GL11.glDisable(3089);
               }

               if (var8) {
                  GL11.glEnable(3042);
               } else {
                  GL11.glDisable(3042);
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public static void draw(int var0, int var1, int var2, int var3, int var4, int var5) {
      int var6 = GL20.glGetUniformLocation(var3, "ApertureValid");
      int var7 = GL20.glGetUniformLocation(var3, "ApertureMask");
      if (var6 >= 0 && var7 >= 0) {
         int var8 = GL11.glGetInteger(34016);
         GL13.glActiveTexture(33985);
         int var9 = GL11.glGetInteger(32873);

         try {
            boolean var10 = capture(var3, var4, var5);
            GL11.glBindTexture(3553, var10 ? mask : var9);
            if (var10) {
               GL30.glGenerateMipmap(3553);
            }

            GL20.glUniform1i(var7, 1);
            GL20.glUniform1i(var6, var10 ? 1 : 0);
            GL13.glActiveTexture(var8);
            ScopeDepthRev196.draw(var0, var1, var2);
         } finally {
            GL13.glActiveTexture(33985);
            GL11.glBindTexture(3553, var9);
            GL13.glActiveTexture(var8);
         }
      } else {
         ScopeDepthRev196.draw(var0, var1, var2);
      }
   }
}
