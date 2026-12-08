package vn.taczdof;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public final class ShaderFramebufferCompat {
   private static final int DRAW = 36009;
   private static final int COLOR = 36064;
   private static final int DEPTH = 36096;
   private static final int STENCIL = 36128;
   private static final int TYPE = 36048;
   private static final int NAME = 36049;
   private static final int TEX = 5890;
   private static final int RBO = 36161;
   private static int fbo;
   private static boolean announced;
   private static boolean flipAnnounced;
   private static final Map<String, Method> GL = new HashMap<>();

   private ShaderFramebufferCompat() {
   }

   static int gl(String var0, String var1, int... var2) throws Exception {
      String var3 = var0 + "." + var1 + "/" + var2.length;
      Method var4 = GL.get(var3);
      if (var4 == null) {
         Class[] var5 = new Class[var2.length];
         Arrays.fill(var5, int.class);
         var4 = Class.forName("org.lwjgl.opengl." + var0).getMethod(var1, var5);
         GL.put(var3, var4);
      }

      Object[] var8 = new Object[var2.length];

      for (int var6 = 0; var6 < var2.length; var6++) {
         var8[var6] = var2[var6];
      }

      return var4.invoke(null, var8) instanceof Number var7 ? var7.intValue() : 0;
   }

   static ShaderFramebufferCompat.Attachment read(int var0) throws Exception {
      int var1 = gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var0, 36048);
      if (var1 == 0) {
         return new ShaderFramebufferCompat.Attachment(0, 0, 0, 0, 0, false);
      } else {
         int var2 = gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var0, 36049);
         if (var1 == 36161) {
            return new ShaderFramebufferCompat.Attachment(var1, var2, 0, 0, 0, false);
         } else if (var1 != 5890) {
            throw new IllegalStateException("unknown stencil attachment type " + var1);
         } else {
            return new ShaderFramebufferCompat.Attachment(
               var1,
               var2,
               gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var0, 36050),
               gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var0, 36051),
               gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var0, 36052),
               gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var0, 36263) != 0
            );
         }
      }
   }

   static boolean supported(ShaderFramebufferCompat.Attachment var0) {
      return var0.type == 0
         || var0.id > 0 && (var0.type == 36161 || var0.type == 5890 && var0.level == 0 && var0.face == 0 && var0.layer == 0 && !var0.layered);
   }

   static void attach(int var0, ShaderFramebufferCompat.Attachment var1) throws Exception {
      if (!supported(var1)) {
         throw new IllegalStateException("unsupported optic attachment " + var1);
      }

      if (var1.type == 36161) {
         gl("GL30", "glFramebufferRenderbuffer", 36009, var0, 36161, var1.id);
      } else {
         gl("GL30", "glFramebufferTexture2D", 36009, var0, 3553, var1.id, 0);
      }
   }

   static void reset() {
      announced = false;
      flipAnnounced = false;
   }

   static int boundSceneTexture(int var0, int var1) {
      try {
         if (gl("GL11", "glGetInteger", 36006) <= 0) {
            return 0;
         }

         int var2 = Math.min(16, Math.max(0, gl("GL11", "glGetInteger", 34852)));
         int var3 = 0;

         for (int var4 = 0; var4 < var2; var4++) {
            int var5 = gl("GL11", "glGetInteger", 34853 + var4);
            if (var5 >= 36064 && var5 <= 36095 && gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var5, 36048) == 5890) {
               int var6 = gl("GL30", "glGetFramebufferAttachmentParameteri", 36009, var5, 36049);
               if (var6 > 0 && (var6 == var0 || var6 == var1)) {
                  if (var3 != 0 && var3 != var6) {
                     return 0;
                  }

                  var3 = var6;
               }
            }
         }

         return var3;
      } catch (Exception | LinkageError var7) {
         return 0;
      }
   }

   public static void draw(int var0, int var1) throws Exception {
      if (DynamicShaderCompat.isSceneTexture(var0) && DynamicShaderCompat.isSceneTexture(var1)) {
         if (var0 != var1 && !flipAnnounced) {
            flipAnnounced = true;
            System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] verified scene buffer transition: " + var0 + " -> " + var1);
         }

         int var2 = gl("GL11", "glGetInteger", 36006);
         if (var2 <= 0) {
            throw new IllegalStateException("optic draw has no FBO");
         }

         ShaderFramebufferCompat.Attachment var3 = read(36128);
         ShaderFramebufferCompat.Attachment var4 = read(36096);
         if (var3.type == 0) {
            throw new IllegalStateException("optic FBO has no stencil attachment");
         }

         if (supported(var3) && supported(var4)) {
            if (fbo == 0) {
               fbo = gl("GL30", "glGenFramebuffers");
            }

            if (fbo <= 0) {
               throw new IllegalStateException("cannot create PiP draw FBO");
            }

            try {
               gl("GL30", "glBindFramebuffer", 36009, fbo);
               gl("GL30", "glFramebufferTexture2D", 36009, 36064, 3553, var1, 0);
               attach(36096, var4);
               attach(36128, var3);
               gl("GL11", "glDrawBuffer", 36064);
               int var5 = gl("GL30", "glCheckFramebufferStatus", 36009);
               if (var5 != 36053) {
                  throw new IllegalStateException("optic draw FBO incomplete: 0x" + Integer.toHexString(var5));
               }

               if (!read(36128).equals(var3) || !read(36096).equals(var4)) {
                  throw new IllegalStateException("optic stencil/depth not preserved");
               }

               int var6 = NativeLensPip.successDraws();
               NativeLensPip.drawInNativeStencil();
               if (!announced && NativeLensPip.successDraws() > var6) {
                  announced = true;
                  System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] PiP drawn with shared optic stencil; depth=" + var4.type + " stencil=" + var3.type);
               }
            } finally {
               gl("GL30", "glBindFramebuffer", 36009, var2);
            }
         } else {
            throw new IllegalStateException("unsupported optic attachment layout");
         }
      } else {
         throw new IllegalStateException("scene texture not part of current pipeline: " + var0 + " -> " + var1);
      }
   }

   record Attachment(int type, int id, int level, int face, int layer, boolean layered) {
   }
}
