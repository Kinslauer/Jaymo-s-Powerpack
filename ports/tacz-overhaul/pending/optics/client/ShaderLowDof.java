package vn.taczdof;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

public final class ShaderLowDof {
   private static int fbo;
   private static int copy;
   private static int program;
   private static int vao;
   private static int width;
   private static int height;
   private static boolean warned;
   private static boolean announced;
   private static boolean highAnnounced;
   private static boolean failed;
   private static final String VERT = "#version 150\nout vec2 uv;\nvoid main(){ uv=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2)); gl_Position=vec4(uv*2.0-1.0,0,1); }\n";
   private static final String FRAG = "#version 150\nuniform sampler2D Scene, SceneDepth;\nuniform int DepthGuard;\nuniform vec2 Size;\nuniform float Opacity, Pixels, Edge, ScopeMode, ScopeRadius, ScopeFeather;\nin vec2 uv;\nout vec4 fragColor;\nvec4 sampleAt(vec2 p){vec2 h=0.5/Size; return texture(Scene,clamp(p,h,1.0-h));}\nvoid main(){\n    vec4 original=sampleAt(uv);\n    float ed=min(min(uv.x,1.0-uv.x),min(uv.y,1.0-uv.y));\n    float rad=length(vec2((uv.x-0.5)*0.82,uv.y-0.5));\n    float mask=max(mix(0.65,1.0,smoothstep(0.06,0.38,rad)),1.0-smoothstep(0.01,max(0.05,Edge),ed));\n    float r=length((uv-0.5)*vec2(Size.x/max(Size.y,1.0),1.0));\n    float highMask=smoothstep(max(0.0,ScopeRadius-ScopeFeather),ScopeRadius+ScopeFeather,r);\n    mask=mix(mask,highMask,ScopeMode);\n    float blend=clamp(Opacity,0.0,1.0)*mask;\n    if(blend<=0.001 || Pixels<=0.001){fragColor=original;return;}\n    float stepPx=mix(clamp(Pixels*0.32,0.08,6.4),clamp(Pixels*0.26,0.35,2.2),ScopeMode);\n    float sigma=mix(max(0.12,Pixels*0.50),max(0.55,Pixels*0.48),ScopeMode);\n    ivec2 sz=ivec2(Size),center=clamp(ivec2(gl_FragCoord.xy),ivec2(0),sz-1);\n    float z=1.0;\n    if(DepthGuard!=0){z=texelFetch(SceneDepth,center,0).r;if(z<0.59){fragColor=original;return;}}\n    // Symmetric two-ring quadrature; no temporal jitter, no cross-depth samples.\n    // Inner and outer rings integrate radial Gaussian mass over their annuli.\n    const vec2 dirs[8]=vec2[8](vec2(1,0),vec2(.70710678,.70710678),vec2(0,1),vec2(-.70710678,.70710678),vec2(-1,0),vec2(-.70710678,-.70710678),vec2(0,-1),vec2(.70710678,-.70710678));\n    float r1=1.35*stepPx, r2=2.65*stepPx;\n    float w1=exp(-0.5*r1*r1/(sigma*sigma))*1.35;\n    float w2=exp(-0.5*r2*r2/(sigma*sigma))*1.85;\n    vec3 blurred=original.rgb;float total=1.0;\n    int rings=ScopeMode>0.5?1:2;\n    for(int ring=0;ring<rings;ring++){\n     float radius=ring==0?r1:r2, weight=ring==0?w1:w2;\n     if(ScopeMode>0.5){radius=sqrt((w1*r1*r1+w2*r2*r2)/max(w1+w2,0.00001));weight=w1+w2;}\n     for(int i=0;i<8;i++){\n      vec2 d=dirs[i];if(ring==1)d=vec2(.92387953*d.x-.38268343*d.y,.38268343*d.x+.92387953*d.y);\n      vec2 shift=d*radius;\n      if(DepthGuard!=0){\n       ivec2 q=clamp(center+ivec2(round(shift)),ivec2(0),sz-1);\n       float depth=texelFetch(SceneDepth,q,0).r;\n       float limit=max(0.0015,0.10*max(1.0-z,1.0-depth));\n       float a=(depth>=0.59?1.0:0.0)*(1.0-smoothstep(limit,limit*3.0,abs(depth-z)))*weight;\n       if(a>0.00001){blurred+=texelFetch(Scene,q,0).rgb*a;total+=a;}\n      }else{blurred+=sampleAt(uv+shift/Size).rgb*weight;total+=weight;}\n     }\n    }\n    fragColor=vec4(mix(original.rgb,blurred/max(total,0.00001),blend),original.a);\n}\n";
   private static final int[] CAPS = new int[]{2929, 2960, 3089, 2884, 36281, 35977, 32925, 32926, 32928, 3058};

   public static boolean enabled(DofSettings var0) {
      return var0 != null
         && var0.enabled
         && Float.isFinite(var0.lowOpacity)
         && Float.isFinite(var0.lowBlurPixels)
         && var0.lowOpacity > 0.001F
         && var0.lowBlurPixels > 0.001F;
   }

   public static boolean highEnabled(DofSettings var0) {
      return var0 != null
         && var0.enabled
         && Float.isFinite(var0.highOpacity)
         && Float.isFinite(var0.highBlurPixels)
         && var0.highOpacity > 0.001F
         && var0.highBlurPixels > 0.001F;
   }

   public static boolean enabledOrPip(DofSettings var0) {
      return var0 != null && (var0.fakePipEnabled || enabled(var0) || highEnabled(var0));
   }

   public static boolean lateEligible(boolean var0, DofSettings var1) {
      return var1 != null && (var0 ? var1.fakePipEnabled || highEnabled(var1) : enabled(var1));
   }

   public static void resetPipeline() {
      warned = false;
      announced = false;
      highAnnounced = false;
      failed = false;
   }

   public static void apply(boolean var0, float var1, DofSettings var2, boolean var3) {
      if ((var0 ? highEnabled(var2) : enabled(var2)) && Float.isFinite(var1) && !(var1 <= 0.005F) && !failed && DynamicShaderCompat.canCapture()) {
         if (!var3 && !warned) {
            warned = true;
            System.out.println("[TaCZ Overhaul][LOW_DOF] using early world capture fallback (before hand)");
         }

         try {
            float var4 = LowDofStrength.opacity(var1, var0, var2);
            var4 = SmoothScrollZoom.dofOpacity(var4, var1, var0, var2);
            float var5 = Math.min(var0 ? 60.0F : 20.0F, var0 ? var2.highBlurPixels : var2.lowBlurPixels);
            var5 = SmoothScrollZoom.dofPixels(var5, var0, var2);
            render(WarfieldPipBridge.dofTexture(), var4, var5, var2.lowEdgeWidth, var0, var2.scopeRadius, var2.edgeFeather);
            LowDofStrength.report(var1, var0, var2, "shader");
         } catch (Exception | LinkageError var6) {
            failed = true;
            System.err.println("[TaCZ Overhaul][LOW_DOF] disabled until pipeline reload: " + var6);
         }
      }
   }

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

   private static void prepare(int var0, int var1) {
      if (program == 0) {
         int var2 = 0;
         int var3 = 0;
         int var4 = 0;

         try {
            var2 = compile(
               35633, "#version 150\nout vec2 uv;\nvoid main(){ uv=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2)); gl_Position=vec4(uv*2.0-1.0,0,1); }\n"
            );
            var3 = compile(
               35632,
               "#version 150\nuniform sampler2D Scene, SceneDepth;\nuniform int DepthGuard;\nuniform vec2 Size;\nuniform float Opacity, Pixels, Edge, ScopeMode, ScopeRadius, ScopeFeather;\nin vec2 uv;\nout vec4 fragColor;\nvec4 sampleAt(vec2 p){vec2 h=0.5/Size; return texture(Scene,clamp(p,h,1.0-h));}\nvoid main(){\n    vec4 original=sampleAt(uv);\n    float ed=min(min(uv.x,1.0-uv.x),min(uv.y,1.0-uv.y));\n    float rad=length(vec2((uv.x-0.5)*0.82,uv.y-0.5));\n    float clear=length((uv-0.5)/vec2(0.30,0.34));\n    float mask=smoothstep(0.82,1.55,clear);\n    mask=max(mask,1.0-smoothstep(0.01,clamp(Edge,0.05,0.14),ed));\n    mask*=smoothstep(0.82,1.20,clear);\n    float r=length((uv-0.5)*vec2(Size.x/max(Size.y,1.0),1.0));\n    float highMask=smoothstep(max(0.0,ScopeRadius-ScopeFeather),ScopeRadius+ScopeFeather,r);\n    mask=mix(mask,highMask,ScopeMode);\n    float blend=clamp(Opacity,0.0,1.0)*mask;\n    if(blend<=0.001 || Pixels<=0.001){fragColor=original;return;}\n    float stepPx=mix(clamp(Pixels*0.32,0.08,6.4),clamp(Pixels*0.26,0.35,2.2),ScopeMode);\n    float sigma=mix(max(0.12,Pixels*0.50),max(0.55,Pixels*0.48),ScopeMode);\n    ivec2 sz=ivec2(Size),center=clamp(ivec2(gl_FragCoord.xy),ivec2(0),sz-1);\n    float z=1.0;\n    if(DepthGuard!=0){z=texelFetch(SceneDepth,center,0).r;if(z<0.59){fragColor=original;return;}}\n    // Symmetric two-ring quadrature; no temporal jitter, no cross-depth samples.\n    // Inner and outer rings integrate radial Gaussian mass over their annuli.\n    const vec2 dirs[8]=vec2[8](vec2(1,0),vec2(.70710678,.70710678),vec2(0,1),vec2(-.70710678,.70710678),vec2(-1,0),vec2(-.70710678,-.70710678),vec2(0,-1),vec2(.70710678,-.70710678));\n    float r1=1.35*stepPx, r2=2.65*stepPx;\n    float w1=exp(-0.5*r1*r1/(sigma*sigma))*1.35;\n    float w2=exp(-0.5*r2*r2/(sigma*sigma))*1.85;\n    vec3 blurred=original.rgb;float total=1.0;\n    int rings=ScopeMode>0.5?1:2;\n    for(int ring=0;ring<rings;ring++){\n     float radius=ring==0?r1:r2, weight=ring==0?w1:w2;\n     if(ScopeMode>0.5){radius=sqrt((w1*r1*r1+w2*r2*r2)/max(w1+w2,0.00001));weight=w1+w2;}\n     for(int i=0;i<8;i++){\n      vec2 d=dirs[i];if(ring==1)d=vec2(.92387953*d.x-.38268343*d.y,.38268343*d.x+.92387953*d.y);\n      vec2 shift=d*radius;\n      if(DepthGuard!=0){\n       ivec2 q=clamp(center+ivec2(round(shift)),ivec2(0),sz-1);\n       float depth=texelFetch(SceneDepth,q,0).r;\n       float limit=max(0.0015,0.10*max(1.0-z,1.0-depth));\n       float a=(depth>=0.59?1.0:0.0)*(1.0-smoothstep(limit,limit*3.0,abs(depth-z)))*weight;\n       if(a>0.00001){blurred+=texelFetch(Scene,q,0).rgb*a;total+=a;}\n      }else{blurred+=sampleAt(uv+shift/Size).rgb*weight;total+=weight;}\n     }\n    }\n    fragColor=vec4(mix(original.rgb,blurred/max(total,0.00001),blend),original.a);\n}\n"
            );
            var4 = GL20.glCreateProgram();
            GL20.glAttachShader(var4, var2);
            GL20.glAttachShader(var4, var3);
            GL20.glLinkProgram(var4);
            if (GL20.glGetProgrami(var4, 35714) == 0) {
               throw new IllegalStateException(GL20.glGetProgramInfoLog(var4));
            }

            vao = GL30.glGenVertexArrays();
            program = var4;
            var4 = 0;
         } finally {
            if (var4 != 0) {
               GL20.glDeleteProgram(var4);
            }

            if (var2 != 0) {
               GL20.glDeleteShader(var2);
            }

            if (var3 != 0) {
               GL20.glDeleteShader(var3);
            }
         }
      }

      if (fbo == 0) {
         fbo = GL30.glGenFramebuffers();
      }

      if (copy == 0) {
         copy = GL11.glGenTextures();
      }

      GL11.glBindTexture(3553, copy);
      if (var0 != width || var1 != height) {
         GL11.glTexParameteri(3553, 10241, 9729);
         GL11.glTexParameteri(3553, 10240, 9729);
         GL11.glTexParameteri(3553, 10242, 33071);
         GL11.glTexParameteri(3553, 10243, 33071);
         int var13 = GL11.glGetInteger(35055);

         try {
            GL15.glBindBuffer(35052, 0);
            GL11.glTexImage2D(3553, 0, 34842, var0, var1, 0, 6408, 5126, (ByteBuffer)null);
         } finally {
            GL15.glBindBuffer(35052, var13);
         }

         width = var0;
         height = var1;
      }
   }

   private static void render(int var0, float var1, float var2, float var3, boolean var4, float var5, float var6) {
      if (var0 > 0 && GL11.glIsTexture(var0)) {
         int var7 = GL11.glGetInteger(36010);
         int var8 = GL11.glGetInteger(36006);
         int var9 = GL11.glGetInteger(35725);
         int var10 = GL11.glGetInteger(34229);
         int var11 = GL11.glGetInteger(34016);
         IntBuffer var12 = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asIntBuffer();
         GL11.glGetIntegerv(2978, var12);
         ByteBuffer var13 = ByteBuffer.allocateDirect(4);
         GL30.glGetBooleani_v(3107, 0, var13);
         boolean var14 = GL30.glIsEnabledi(3042, 0);
         boolean[] var15 = new boolean[CAPS.length];

         for (int var16 = 0; var16 < CAPS.length; var16++) {
            var15[var16] = GL11.glIsEnabled(CAPS[var16]);
         }

         GL13.glActiveTexture(33984);
         int var28 = GL11.glGetInteger(32873);
         int var17 = GL11.glGetInteger(35097);

         try {
            GL11.glBindTexture(3553, var0);
            int var18 = GL11.glGetTexLevelParameteri(3553, 0, 4096);
            int var19 = GL11.glGetTexLevelParameteri(3553, 0, 4097);
            if (var18 <= 0 || var19 <= 0 || var18 > 16384 || var19 > 16384) {
               throw new IllegalStateException("invalid shader scene size");
            }

            prepare(var18, var19);
            GL30.glBindFramebuffer(36160, fbo);
            GL30.glFramebufferTexture2D(36160, 36064, 3553, var0, 0);
            GL11.glReadBuffer(36064);
            GL11.glDrawBuffer(36064);
            if (GL30.glCheckFramebufferStatus(36160) != 36053) {
               throw new IllegalStateException("incomplete shader DOF FBO");
            }

            GL11.glBindTexture(3553, copy);
            GL11.glCopyTexSubImage2D(3553, 0, 0, 0, 0, 0, var18, var19);
            GL33.glBindSampler(0, 0);

            for (int var23 : CAPS) {
               GL11.glDisable(var23);
            }

            GL30.glDisablei(3042, 0);
            GL30.glColorMaski(0, true, true, true, true);
            GL11.glViewport(0, 0, var18, var19);
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "Scene"), 0);
            GL20.glUniform2f(GL20.glGetUniformLocation(program, "Size"), var18, var19);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "Opacity"), var1);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "Pixels"), var2);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "Edge"), Float.isFinite(var3) ? var3 : 0.2F);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "ScopeMode"), var4 ? 1.0F : 0.0F);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "ScopeRadius"), Float.isFinite(var5) ? Math.max(0.035F, Math.min(0.45F, var5)) : 0.18F);
            GL20.glUniform1f(GL20.glGetUniformLocation(program, "ScopeFeather"), Float.isFinite(var6) ? Math.max(0.002F, Math.min(0.12F, var6)) : 0.02F);
            ScopeEdgeGuard.draw(4, 0, 3, program, var18, var19, var8);
            if (var4 ? !highAnnounced : !announced) {
               if (var4) {
                  highAnnounced = true;
               } else {
                  announced = true;
               }

               System.out
                  .println(
                     "[TaCZ Overhaul][LOW_DOF] "
                        + (var4 ? "HIGH" : "LOW")
                        + " shader ADS blur rendered "
                        + var18
                        + "x"
                        + var19
                        + " target="
                        + var0
                        + " pixels="
                        + var2
                        + " opacity="
                        + var1
                  );
            }
         } finally {
            GL30.glBindFramebuffer(36008, var7);
            GL30.glBindFramebuffer(36009, var8);
            GL20.glUseProgram(var9);
            GL30.glBindVertexArray(var10);
            GL11.glViewport(var12.get(0), var12.get(1), var12.get(2), var12.get(3));
            GL30.glColorMaski(0, var13.get(0) != 0, var13.get(1) != 0, var13.get(2) != 0, var13.get(3) != 0);
            if (var14) {
               GL30.glEnablei(3042, 0);
            } else {
               GL30.glDisablei(3042, 0);
            }

            int var25 = 0;

            while (true) {
               if (var25 >= CAPS.length) {
                  GL33.glBindSampler(0, var17);
                  GL11.glBindTexture(3553, var28);
                  GL13.glActiveTexture(var11);
               } else {
                  if (var15[var25]) {
                     GL11.glEnable(CAPS[var25]);
                  } else {
                     GL11.glDisable(CAPS[var25]);
                  }

                  var25++;
               }
            }
         }
      } else {
         throw new IllegalStateException("invalid shader scene texture");
      }
   }
}
