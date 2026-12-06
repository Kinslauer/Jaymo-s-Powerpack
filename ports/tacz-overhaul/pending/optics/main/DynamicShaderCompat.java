package vn.taczdof;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;

public final class DynamicShaderCompat {
   private static Class<?> irisClass;
   private static Class<?> apiClass;
   private static Method apiInstance;
   private static Method shaderInUse;
   private static Method shadowPass;
   private static Method pipelineManager;
   private static Object pipeline;
   private static DynamicShaderCompat.Layout layout;
   private static boolean shader;
   private static boolean shadow;
   private static boolean reported;
   private static boolean reportedFailure;
   private static String lastStatus = "";
   private static String lastPack = "";
   private static long nextProbe = System.nanoTime();
   private static Class<?> detectedIris;
   private static Class<?> detectedApi;
   private static boolean detectionAnnounced;
   private static boolean bootAnnounced;
   private static boolean readyAnnounced;
   private static boolean attachmentAnnounced;
   private static final ClassValue<DynamicShaderCompat.Layout> LAYOUTS = new ClassValue<DynamicShaderCompat.Layout>() {
      protected DynamicShaderCompat.Layout computeValue(Class<?> var1) {
         return new DynamicShaderCompat.Layout(var1);
      }
   };
   private static final ClassValue<DynamicShaderCompat.TargetAccess> TARGETS = new ClassValue<DynamicShaderCompat.TargetAccess>() {
      protected DynamicShaderCompat.TargetAccess computeValue(Class<?> var1) {
         return new DynamicShaderCompat.TargetAccess(var1);
      }
   };
   private static final ClassValue<Method> TARGET_GET = new ClassValue<Method>() {
      protected Method computeValue(Class<?> var1) {
         try {
            return var1.getMethod("get", int.class);
         } catch (ReflectiveOperationException var3) {
            throw new IllegalStateException(var3);
         }
      }
   };
   private static final ClassValue<Method> PIPELINE_GET = new ClassValue<Method>() {
      protected Method computeValue(Class<?> var1) {
         try {
            return var1.getMethod("getPipelineNullable");
         } catch (NoSuchMethodException var5) {
            try {
               return var1.getMethod("getPipeline");
            } catch (NoSuchMethodException var4) {
               throw new IllegalStateException(var4);
            }
         }
      }
   };

   private DynamicShaderCompat() {
   }

   public static boolean detect() {
      if (!bootAnnounced) {
         bootAnnounced = true;
         System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] render recovery v3 active");
      }

      if (detectedIris == null && System.nanoTime() - nextProbe >= 0L) {
         nextProbe = System.nanoTime() + 2000000000L;

         for (String var3 : new String[]{"net.irisshaders.iris", "net.coderbot.iris"}) {
            Class var4 = load(var3 + ".Iris");
            if (var4 != null) {
               detectedIris = var4;
               detectedApi = load(var3 + ".api.v0.IrisApi");
               break;
            }
         }
      }

      if (detectedIris == null) {
         if (!detectionAnnounced) {
            detectionAnnounced = true;
            System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] Iris/Oculus class not found; native ADS path");
         }

         return false;
      } else {
         if (detectedApi == null && System.nanoTime() - nextProbe >= 0L) {
            nextProbe = System.nanoTime() + 2000000000L;
            detectedApi = load(detectedIris.getName().replaceAll("\\.Iris$", "") + ".api.v0.IrisApi");
         }

         return active(detectedIris, detectedApi);
      }
   }

   private static Class<?> load(String var0) {
      for (ClassLoader var4 : new ClassLoader[]{DynamicShaderCompat.class.getClassLoader(), Thread.currentThread().getContextClassLoader()}) {
         try {
            return Class.forName(var0, false, var4);
         } catch (ClassNotFoundException | LinkageError | RuntimeException var6) {
         }
      }

      return null;
   }

   private static String details(Throwable var0) {
      while (var0 instanceof InvocationTargetException var1 && var1.getCause() != null) {
         var0 = var1.getCause();
      }

      return var0.getClass().getSimpleName() + ": " + var0.getMessage();
   }

   private static String packName(Class<?> var0) {
      try {
         Method var1 = method(var0, "getCurrentPackName");
         return var1 == null ? "unknown" : String.valueOf(var1.invoke(null));
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var2) {
         return "unknown";
      }
   }

   private static void status(String var0) {
      if (!var0.equals(lastStatus)) {
         lastStatus = var0;
         System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] " + var0);
      }
   }

   private static Method method(Class<?> var0, String var1) {
      try {
         return var0.getMethod(var1);
      } catch (NoSuchMethodException var3) {
         return null;
      }
   }

   private static Field field(Class<?> var0, String... var1) {
      for (String var5 : var1) {
         for (Class var6 = var0; var6 != null; var6 = var6.getSuperclass()) {
            try {
               Field var7 = var6.getDeclaredField(var5);
               if (var7.trySetAccessible()) {
                  return var7;
               }
            } catch (NoSuchFieldException | RuntimeException var8) {
            }
         }
      }

      return null;
   }

   private static Object read(Object var0, Method var1, Field var2) throws ReflectiveOperationException {
      if (var1 != null) {
         return var1.invoke(var0);
      } else if (var2 != null) {
         return var2.get(var0);
      } else {
         throw new NoSuchFieldException("Iris pipeline phase unavailable");
      }
   }

   private static void change(Object var0) {
      if (var0 != pipeline) {
         pipeline = var0;
         layout = var0 == null ? null : LAYOUTS.get(var0.getClass());
         reported = false;
         reportedFailure = false;
         readyAnnounced = false;
         attachmentAnnounced = false;
         WarfieldPipBridge.resetPipeline();
         WarfieldLateHand.resetPipeline();
         ShaderLowDof.resetPipeline();
         NativeLensPip.resetPipeline();
         DofClientEvents.resetShaderPipeline();
         PipRecovery.resetShaderPipeline();
         PipStencilSafety.resetShaderPipeline();
         ShaderFramebufferCompat.reset();
         if (var0 != null) {
            System.out
               .println("[TaCZ Overhaul][DYNAMIC_SHADER] pipeline=" + var0.getClass().getName() + " phaseAdapter=" + (layout != null && layout.supported()));
         }
      }
   }

   public static boolean active(Class<?> var0, Class<?> var1) {
      if (var0 == null) {
         return false;
      }

      if (var1 == null) {
         shader = true;
         shadow = true;
         change(null);
         status("Iris/Oculus found, IrisApi unavailable; safe ADS only");
         return true;
      }

      try {
         if (irisClass != var0 || apiClass != var1) {
            apiInstance = var1.getMethod("getInstance");
            shaderInUse = var1.getMethod("isShaderPackInUse");
            shadowPass = method(var1, "isRenderingShadowPass");
            pipelineManager = method(var0, "getPipelineManager");
            irisClass = var0;
            apiClass = var1;
         }

         Object var2 = apiInstance.invoke(null);
         shader = Boolean.TRUE.equals(shaderInUse.invoke(var2));
         shadow = shader && (shadowPass == null || Boolean.TRUE.equals(shadowPass.invoke(var2)));
         if (!shader) {
            change(null);
            lastPack = "";
            status("API active=false; shader not in use (native ADS)");
            return false;
         }

         if (shadow) {
            if (shadowPass == null) {
               status("API active=true; shadow-pass API unavailable; safe ADS only");
            }

            return true;
         } else {
            try {
               if (pipelineManager == null) {
                  throw new NoSuchMethodException("getPipelineManager");
               }

               Object var3 = pipelineManager.invoke(null);
               Object var4 = var3 == null ? null : PIPELINE_GET.get(var3.getClass()).invoke(var3);
               if (var4 instanceof Optional var5) {
                  var4 = var5.orElse(null);
               }

               String var8 = packName(var0);
               if (!var8.equals(lastPack)) {
                  lastPack = var8;
                  status("API active=true; pack=" + var8 + "; renderer=" + var0.getName());
               }

               change(var4);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError var6) {
               change(null);
               note("pipeline unavailable: " + details(var6));
            }

            return true;
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var7) {
         shader = true;
         shadow = true;
         change(null);
         status("shader API error: " + details(var7) + "; safe ADS only");
         return true;
      }
   }

   public static boolean shadow() {
      return shader && shadow;
   }

   public static boolean usable() {
      return shader && !shadow && pipeline != null && layout != null && layout.supported();
   }

   static void note(String var0) {
      if (!reportedFailure) {
         reportedFailure = true;
         System.err.println("[TaCZ Overhaul][DYNAMIC_SHADER] " + var0 + "; using safe ADS fallback");
      }
   }

   public static boolean canCapture() {
      if (usable()) {
         try {
            Object var0 = target(currentTargets());
            DynamicShaderCompat.TargetAccess var1 = TARGETS.get(var0.getClass());
            validate(var0, var1, 0, 0);
            boolean var2 = layout.flipped(pipeline);
            if (number((var2 ? var1.alt : var1.main).invoke(var0)) <= 0) {
               throw new IllegalStateException("invalid scene texture");
            }

            if (!readyAnnounced) {
               readyAnnounced = true;
               System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] capture target ready; pack=" + lastPack);
            }

            return true;
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var3) {
            note("color target unavailable: " + details(var3));
            return false;
         }
      } else {
         if (shader && !shadow) {
            note(
               "unsupported or not-ready shader pipeline: "
                  + (
                     pipeline == null
                        ? "null"
                        : pipeline.getClass().getName()
                           + "; targets="
                           + (layout.targets != null)
                           + " phase="
                           + (layout.before != null || layout.beforeField != null)
                           + " prepare="
                           + (layout.early != null || layout.earlyField != null)
                           + " deferred="
                           + (layout.late != null || layout.lateField != null)
                  )
            );
         }

         return false;
      }
   }

   private static Object target(Object var0) throws ReflectiveOperationException {
      Object var1 = TARGET_GET.get(var0.getClass()).invoke(var0, 0);
      if (var1 == null) {
         throw new IllegalStateException("colortex0 unavailable");
      } else {
         return var1;
      }
   }

   public static Object currentTargets() throws ReflectiveOperationException {
      if (!usable()) {
         throw new IllegalStateException("unsupported shader pipeline/phase");
      } else {
         Object var0 = layout.targets.get(pipeline);
         if (var0 == null) {
            throw new IllegalStateException("no render targets");
         } else {
            return var0;
         }
      }
   }

   public static boolean formatSupported(int var0) {
      return switch (var0) {
         case 6407, 6408, 32849, 32852, 32856, 32857, 32859, 34836, 34837, 34842, 34843, 35898, 35904, 35905, 35906, 35907 -> true;
         default -> false;
      };
   }

   private static int number(Object var0) {
      if (var0 instanceof Number var1) {
         return var1.intValue();
      } else {
         throw new IllegalStateException("invalid texture metadata");
      }
   }

   private static void validate(Object var0, DynamicShaderCompat.TargetAccess var1, int var2, int var3) throws ReflectiveOperationException {
      if (!var1.supported()) {
         throw new IllegalStateException("incomplete render target API");
      }

      int var4 = number(var1.width.invoke(var0));
      int var5 = number(var1.height.invoke(var0));
      if (var4 >= 1 && var5 >= 1 && var4 <= 16384 && var5 <= 16384 && (var2 <= 0 || var2 == var4 && var3 == var5)) {
         Object var6 = var1.format.invoke(var0);
         if (var6 == null) {
            throw new IllegalStateException("missing internal format");
         }

         int var7 = var6 instanceof Number ? number(var6) : number(var6.getClass().getMethod("getGlFormat").invoke(var6));
         if (!formatSupported(var7)) {
            throw new IllegalStateException("unsupported color format 0x" + Integer.toHexString(var7));
         }
      } else {
         throw new IllegalStateException("scaled or invalid colortex0: " + var4 + "x" + var5 + " scene=" + var2 + "x" + var3);
      }
   }

   public static int color(Object var0) throws Exception {
      if (var0 != currentTargets()) {
         throw new IllegalStateException("render target generation changed");
      }

      Object var1 = target(var0);
      DynamicShaderCompat.TargetAccess var2 = TARGETS.get(var1.getClass());
      validate(var1, var2, 0, 0);
      boolean var3 = layout.flipped(pipeline);
      int var4 = number(var2.main.invoke(var1));
      int var5 = number(var2.alt.invoke(var1));
      int var6 = var3 ? var5 : var4;
      if (var6 <= 0) {
         throw new IllegalStateException("invalid scene texture");
      }

      int var7 = LateCaptureRev195.boundSceneTexture(var4, var5);
      if (var7 > 0 && var7 != var6) {
         if (!attachmentAnnounced) {
            attachmentAnnounced = true;
            System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] framebuffer attachment overrides phase hint: " + var6 + " -> " + var7);
         }

         var6 = var7;
      }

      var3 = var6 == var5;
      if (!reported) {
         reported = true;
         System.out
            .println(
               "[TaCZ Overhaul][DYNAMIC_SHADER] colortex0=" + (var3 ? "ALT" : "MAIN") + " size=" + var2.width.invoke(var1) + "x" + var2.height.invoke(var1)
            );
      }

      return var6;
   }

   public static boolean isSceneTexture(int var0) throws Exception {
      if (var0 > 0 && usable()) {
         Object var1 = target(currentTargets());
         DynamicShaderCompat.TargetAccess var2 = TARGETS.get(var1.getClass());
         validate(var1, var2, 0, 0);
         return var0 == number(var2.main.invoke(var1)) || var0 == number(var2.alt.invoke(var1));
      } else {
         return false;
      }
   }

   public static int captureSource(int var0, int var1, int var2) {
      if (!WarfieldPipBridge.active()) {
         return var0;
      }

      try {
         Object var3 = target(currentTargets());
         validate(var3, TARGETS.get(var3.getClass()), var1, var2);
         return WarfieldPipBridge.sourceFramebuffer(var0);
      } catch (Exception | LinkageError var4) {
         WarfieldPipBridge.rejectPipeline(var4);
         throw new IllegalStateException("shader capture unsupported", var4);
      }
   }

   public static void guardRefractionCallback(Object var0, Object var1) {
      try {
         String var2 = String.valueOf(var0.getClass().getMethod("getName").invoke(var0));
         if (!(var1.getClass().getMethod("getReturnValue").invoke(var1) instanceof Optional var4 && !var4.isEmpty() && var4.get() instanceof String)) {
            return;
         }

         Optional var5 = var4;
         Optional var6 = guardRefraction(var2, var5);
         if (var6 != var5) {
            var1.getClass().getMethod("setReturnValue", Object.class).invoke(var1, var6);
            System.out.println("[TaCZ Overhaul][DYNAMIC_SHADER] BSL refraction guard applied in memory: " + var2);
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var7) {
      }
   }

   public static Optional<String> guardRefraction(String var0, Optional<String> var1) {
      if (var1 != null
         && !var1.isEmpty()
         && var0 != null
         && (var0.equals("composite") || var0.equals("composite.fsh") || var0.endsWith("/composite") || var0.endsWith("/composite.fsh"))) {
         String var2 = (String)var1.get();
         String var3 = "if (distortMask == 1.0 && z0 > 0.56) {";
         int var4 = var2.indexOf(var3);
         return var4 >= 0
               && var2.indexOf(var3, var4 + 1) < 0
               && var2.contains("vec2 newCoord = texCoord + distort.xy;")
               && var2.contains("z0 = texture2D(depthtex0, newCoord).r;")
               && var2.contains("color.rgb = texture2D(colortex0, newCoord).rgb;")
            ? Optional.of(var2.replace(var3, "if (distortMask == 1.0 && z0 > 0.56 && texture2D(depthtex0, newCoord).r > 0.56) {"))
            : var1;
      } else {
         return var1;
      }
   }

   public static String warfieldPackRev193() {
      return lastPack;
   }

   private static final class Layout {
      final Field targets;
      final Field beforeField;
      final Field earlyField;
      final Field lateField;
      final Method before;
      final Method early;
      final Method late;

      Layout(Class<?> var1) {
         this.targets = DynamicShaderCompat.field(var1, "renderTargets");
         this.before = DynamicShaderCompat.method(var1, "isBeforeTranslucent");
         this.beforeField = DynamicShaderCompat.field(var1, "isBeforeTranslucent", "beforeTranslucent");
         this.early = DynamicShaderCompat.method(var1, "getFlippedAfterPrepare");
         this.earlyField = DynamicShaderCompat.field(var1, "flippedAfterPrepare");
         this.late = DynamicShaderCompat.method(var1, "getFlippedAfterTranslucent");
         this.lateField = DynamicShaderCompat.field(var1, "flippedAfterTranslucent");
      }

      boolean supported() {
         return this.targets != null
            && (this.before != null || this.beforeField != null)
            && (this.early != null || this.earlyField != null)
            && (this.late != null || this.lateField != null);
      }

      boolean flipped(Object var1) throws ReflectiveOperationException {
         if (DynamicShaderCompat.read(var1, this.before, this.beforeField) instanceof Boolean var3) {
            if ((var3 ? DynamicShaderCompat.read(var1, this.early, this.earlyField) : DynamicShaderCompat.read(var1, this.late, this.lateField)) instanceof Set var5
               )
             {
               return var5.contains(0);
            } else {
               throw new IllegalStateException("unknown Iris flip set");
            }
         } else {
            throw new IllegalStateException("unknown Iris phase");
         }
      }
   }

   private static final class TargetAccess {
      final Method main;
      final Method alt;
      final Method width;
      final Method height;
      final Method format;

      TargetAccess(Class<?> var1) {
         this.main = DynamicShaderCompat.method(var1, "getMainTexture");
         this.alt = DynamicShaderCompat.method(var1, "getAltTexture");
         this.width = DynamicShaderCompat.method(var1, "getWidth");
         this.height = DynamicShaderCompat.method(var1, "getHeight");
         this.format = DynamicShaderCompat.method(var1, "getInternalFormat");
      }

      boolean supported() {
         return this.main != null && this.alt != null && this.width != null && this.height != null && this.format != null;
      }
   }
}
