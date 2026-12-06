package vn.taczdof;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL40;

public final class IdleLensGlass {
   private static int program;
   private static int vao;
   private static int fbo;
   private static boolean warned;
   private static boolean disabled;
   private static final String VERT = "#version 150\nout vec2 uv;void main(){uv=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(uv*2.-1.,0.,1.);}";
   private static final String FRAG = "#version 150\nin vec2 uv;out vec4 fragColor;\nuniform float GlassDay;\nvoid main(){\n float band=1.0-smoothstep(0.06,0.34,abs(uv.y+uv.x*0.38-0.75));\n float sky=smoothstep(0.15,0.95,uv.y);\n vec3 tint=mix(vec3(0.12,0.19,0.22),vec3(0.45,0.62,0.68),sky);\n tint+=vec3(0.12,0.15,0.16)*band;\n tint=mix(vec3(0.002,0.004,0.008)*(0.5+sky),tint,GlassDay);\n fragColor=vec4(tint,mix(0.045,0.16+0.11*band,GlassDay));\n}\n";

   private static int compile(int var0, String var1) {
      int var2 = GL20.glCreateShader(var0);
      GL20.glShaderSource(var2, var1);
      GL20.glCompileShader(var2);
      if (GL20.glGetShaderi(var2, 35713) == 0) {
         String var3 = GL20.glGetShaderInfoLog(var2);
         GL20.glDeleteShader(var2);
         throw new IllegalStateException(var3);
      } else {
         return var2;
      }
   }

   private static void prepare() {
      if (program == 0) {
         int var0 = 0;
         int var1 = 0;
         int var2 = 0;

         try {
            var0 = compile(
               35633, "#version 150\nout vec2 uv;void main(){uv=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(uv*2.-1.,0.,1.);}"
            );
            var1 = compile(
               35632,
               "#version 150\nin vec2 uv;out vec4 fragColor;\nuniform float GlassDay;\nvoid main(){\n float band=1.0-smoothstep(0.06,0.34,abs(uv.y+uv.x*0.38-0.75));\n float sky=smoothstep(0.15,0.95,uv.y);\n vec3 tint=mix(vec3(0.12,0.19,0.22),vec3(0.45,0.62,0.68),sky);\n tint+=vec3(0.12,0.15,0.16)*band;\n tint=mix(vec3(0.002,0.004,0.008)*(0.5+sky),tint,GlassDay);\n fragColor=vec4(tint,mix(0.045,0.16+0.11*band,GlassDay));\n}\n"
            );
            var2 = GL20.glCreateProgram();
            GL20.glAttachShader(var2, var0);
            GL20.glAttachShader(var2, var1);
            GL20.glLinkProgram(var2);
            if (GL20.glGetProgrami(var2, 35714) == 0) {
               throw new IllegalStateException(GL20.glGetProgramInfoLog(var2));
            }

            vao = GL30.glGenVertexArrays();
            program = var2;
            var2 = 0;
         } finally {
            if (var0 != 0) {
               GL20.glDeleteShader(var0);
            }

            if (var1 != 0) {
               GL20.glDeleteShader(var1);
            }

            if (var2 != 0) {
               GL20.glDeleteProgram(var2);
            }
         }
      }
   }

   private static int get(int var0) {
      return GL11.glGetInteger(var0);
   }

   private static int[] stencil(boolean var0) {
      int[] var1 = var0 ? new int[]{34816, 36003, 36004, 36005, 34817, 34818, 34819} : new int[]{2962, 2967, 2963, 2968, 2964, 2965, 2966};
      int[] var2 = new int[7];

      for (int var3 = 0; var3 < 7; var3++) {
         var2[var3] = get(var1[var3]);
      }

      return var2;
   }

   private static void restore(int var0, int[] var1) {
      GL20.glStencilFuncSeparate(var0, var1[0], var1[1], var1[2]);
      GL20.glStencilMaskSeparate(var0, var1[3]);
      GL20.glStencilOpSeparate(var0, var1[4], var1[5], var1[6]);
   }

   private static void cap(int var0, boolean var1) {
      if (var1) {
         GL11.glEnable(var0);
      } else {
         GL11.glDisable(var0);
      }
   }

   public static void draw(Object var0) {
      if (!disabled
         && var0 instanceof Enum var1
         && var1.name().startsWith("FIRST_PERSON_")
         && !ScopeEligibility.isAimingNow()
         && !(DofClientEvents.lastAim() > 5.0E-5F)) {
         try {
            if (DynamicShaderCompat.shadow() || !GL11.glIsEnabled(2960) || PipStencilSafety.readStencilBits(3415) < 8) {
               return;
            }

            int var2 = get(36006);
            if (var2 <= 0) {
               return;
            }

            boolean var3 = WarfieldPipBridge.active();
            if (DynamicShaderCompat.shadow()) {
               return;
            }

            int var4 = 0;
            ShaderFramebufferCompat.Attachment var5 = null;
            ShaderFramebufferCompat.Attachment var6 = null;
            if (var3) {
               if (!DynamicShaderCompat.usable()) {
                  return;
               }

               var4 = WarfieldPipBridge.dofTexture();
               if (var4 <= 0) {
                  return;
               }

               var6 = ShaderFramebufferCompat.read(36128);
               var5 = ShaderFramebufferCompat.read(36096);
               if (var6.type() == 0 || !ShaderFramebufferCompat.supported(var6) || !ShaderFramebufferCompat.supported(var5)) {
                  return;
               }
            }

            prepare();
            int var7 = get(35725);
            int var8 = get(34229);
            boolean var9 = GL11.glIsEnabled(2929);
            boolean var10 = GL11.glIsEnabled(2884);
            boolean var11 = GL30.glIsEnabledi(3042, 0);
            int[] var12 = stencil(false);
            int[] var13 = stencil(true);
            int var14 = GL30.glGetIntegeri(32969, 0);
            int var15 = GL30.glGetIntegeri(32968, 0);
            int var16 = GL30.glGetIntegeri(32971, 0);
            int var17 = GL30.glGetIntegeri(32970, 0);
            int var18 = GL30.glGetIntegeri(32777, 0);
            int var19 = GL30.glGetIntegeri(34877, 0);

            try {
               if (var3) {
                  if (fbo == 0) {
                     fbo = GL30.glGenFramebuffers();
                  }

                  GL30.glBindFramebuffer(36009, fbo);
                  GL30.glFramebufferTexture2D(36009, 36064, 3553, var4, 0);
                  ShaderFramebufferCompat.attach(36096, var5);
                  ShaderFramebufferCompat.attach(36128, var6);
                  GL11.glDrawBuffer(36064);
                  if (GL30.glCheckFramebufferStatus(36009) != 36053) {
                     return;
                  }
               }

               GL11.glDisable(2929);
               GL11.glDisable(2884);
               GL30.glEnablei(3042, 0);
               GL40.glBlendEquationSeparatei(0, 32774, 32774);
               GL40.glBlendFuncSeparatei(0, 770, 771, 0, 1);
               GL20.glStencilFuncSeparate(1032, 513, 0, 255);
               GL20.glStencilMaskSeparate(1032, 0);
               GL20.glStencilOpSeparate(1032, 7680, 7680, 7680);
               GL20.glUseProgram(program);
               GlassLightingRev193.uniform(program);
               GL30.glBindVertexArray(vao);
               GL11.glDrawArrays(4, 0, 3);
               return;
            } finally {
               GL30.glBindFramebuffer(36009, var2);
               GL20.glUseProgram(var7);
               GL30.glBindVertexArray(var8);
               restore(1028, var12);
               restore(1029, var13);
               GL40.glBlendFuncSeparatei(0, var14, var15, var16, var17);
               GL40.glBlendEquationSeparatei(0, var18, var19);
               if (var11) {
                  GL30.glEnablei(3042, 0);
               } else {
                  GL30.glDisablei(3042, 0);
               }

               cap(2929, var9);
               cap(2884, var10);
            }
         } catch (Exception | LinkageError var24) {
            disabled = true;
            if (!warned) {
               warned = true;
               System.err.println("[TaCZ Overhaul][IDLE_GLASS] disabled: " + var24);
            }
         }
      }
   }
}
