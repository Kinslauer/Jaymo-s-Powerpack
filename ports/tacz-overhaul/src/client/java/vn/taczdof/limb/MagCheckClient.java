package vn.taczdof.limb;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/**
 * Inspecting a gun shows how full its magazine is, once the animation reaches the point where the magazine comes out.
 * TaCZ's animation objects are read by name, so a change on their side turns this off rather than crashing.
 */
public final class MagCheckClient {
   private static Object pendingOwner;
   private static Object pendingStack;
   private static Object pendingController;
   private static Object pendingRunner;
   private static int pendingTrack = -1;
   private static long triggerNanos;
   private static String visibleText;
   private static Object visibleStack;
   private static int visibleTicks;

   private MagCheckClient() {
   }

   public static synchronized void observe(Object var0, int var1, String var2) {
      try {
         String var3 = lower(var2);
         if (!isInspect(var3)) {
            return;
         }

         Object var4 = localPlayer();
         if (var4 == null) {
            return;
         }

         Object var5 = callAny(var4, new String[]{"getMainHandItem", "getMainHandItem"});
         if (var5 == null || !isTaczGun(var5)) {
            return;
         }

         Object var6 = staticCall("vn.taczdof.limb.GunJamClientRev173", new String[]{"controller"}, var5);
         if (var6 == null || var6 != var0) {
            return;
         }

         clearPending();
         visibleText = null;
         visibleStack = null;
         visibleTicks = 0;
         if (isUnjam(var3) || isExcluded(var3) || isJammed(var5) || isUnjamming()) {
            return;
         }

         Object var7 = currentRunner(var0, var1);
         if (var7 == null) {
            return;
         }

         Object var8 = callAny(var7, new String[]{"getAnimation"});
         if (var8 == null) {
            return;
         }

         String var9 = lower(stringValue(fieldAny(var8, "name")));
         if (var9.length() > 0 && (!isInspect(var9) || isUnjam(var9) || isExcluded(var9))) {
            return;
         }

         double var10 = ejectTimeSeconds(var8);
         if (!(var10 >= 0.0) || Double.isNaN(var10) || Double.isInfinite(var10)) {
            Object var12 = callAny(var8, new String[]{"getMaxEndTimeS"});
            var10 = var12 instanceof Number ? ((Number)var12).doubleValue() * 0.5 : 0.0;
         }

         if (var10 < 0.0) {
            var10 = 0.0;
         }

         pendingOwner = var4;
         pendingStack = var5;
         pendingController = var0;
         pendingRunner = var7;
         pendingTrack = var1;
         triggerNanos = (long)(var10 * 1.0E9);
      } catch (Throwable var13) {
         clearPending();
      }
   }

   public static synchronized void tick(Object var0) {
      try {
         Object var1 = localPlayer();
         if (var1 == null || var0 != var1) {
            return;
         }

         if (visibleTicks > 0) {
            Object var2 = callAny(var1, new String[]{"getMainHandItem", "getMainHandItem"});
            if (var2 == visibleStack && !isJammed(var2) && !isUnjamming()) {
               visibleTicks--;
               if (visibleTicks <= 0) {
                  visibleText = null;
                  visibleStack = null;
               }
            } else {
               visibleText = null;
               visibleStack = null;
               visibleTicks = 0;
            }
         }

         if (pendingRunner == null) {
            return;
         }

         Object var10 = callAny(var1, new String[]{"getMainHandItem", "getMainHandItem"});
         if (var1 != pendingOwner || var10 != pendingStack || isJammed(var10) || isUnjamming()) {
            clearPending();
            return;
         }

         Object var3 = currentRunner(pendingController, pendingTrack);
         if (var3 != pendingRunner) {
            clearPending();
            return;
         }

         Object var4 = callAny(pendingRunner, new String[]{"getAnimation"});
         String var5 = lower(stringValue(fieldAny(var4, "name")));
         if (var5.length() > 0 && !isInspect(var5) || isUnjam(var5) || isExcluded(var5)) {
            clearPending();
            return;
         }

         Object var6 = callAny(pendingRunner, new String[]{"getProgressNs"});
         long var7 = var6 instanceof Number ? ((Number)var6).longValue() : 0L;
         if (var7 >= triggerNanos) {
            visibleStack = pendingStack;
            visibleText = ammoLabel(pendingStack);
            visibleTicks = 60;
            clearPending();
         }
      } catch (Throwable var9) {
         clearPending();
      }
   }

   /** "Full", "Half empty"... beside the hotbar for a few seconds after an inspect pulls the magazine out. */
   public static synchronized void render(GuiGraphicsExtractor graphics) {
      try {
         if (visibleTicks <= 0 || visibleText == null) {
            return;
         }

         Minecraft mc = Minecraft.getInstance();
         if (mc.player == null) {
            return;
         }

         ItemStack held = mc.player.getMainHandItem();
         if (held != visibleStack || isJammed(held) || isUnjamming()) {
            return;
         }

         int width = graphics.guiWidth();
         int height = graphics.guiHeight();
         int textWidth = mc.font.width(visibleText);
         int x = Math.max(Math.min(width / 2 + 91 + 14, width - textWidth - 4), 4);
         graphics.text(mc.font, visibleText, x, height - 16, ammoColor(visibleText), true);
      } catch (RuntimeException | LinkageError e) {
      }
   }

   private static double ejectTimeSeconds(Object var0) {
      Object var1 = callAny(var0, new String[]{"getSoundChannel"});
      if (var1 == null) {
         return -1.0;
      }

      Object var2 = fieldAny(var1, "content");
      if (var2 == null) {
         var2 = callAny(var1, new String[]{"getContent"});
      }

      if (var2 == null) {
         return -1.0;
      }

      Object var3 = fieldAny(var2, "keyframeTimeS");
      Object var4 = fieldAny(var2, "keyframeSoundName");
      if (var3 != null && var4 != null && var3.getClass().isArray() && var4.getClass().isArray()) {
         int var5 = Math.min(Array.getLength(var3), Array.getLength(var4));
         double var6 = Double.POSITIVE_INFINITY;

         for (int var8 = 0; var8 < var5; var8++) {
            Object var9 = Array.get(var3, var8);
            Object var10 = Array.get(var4, var8);
            if (var9 instanceof Number && var10 != null) {
               String var11 = lower(var10.toString());
               if (isMagazineEjectCue(var11)) {
                  var6 = Math.min(var6, ((Number)var9).doubleValue());
               }
            }
         }

         return Double.isInfinite(var6) ? -1.0 : var6;
      } else {
         return -1.0;
      }
   }

   private static boolean isMagazineEjectCue(String var0) {
      return var0.contains("magout")
         || var0.contains("mag_out")
         || var0.contains("magazine_out")
         || var0.contains("magazineout")
         || var0.contains("magoff")
         || var0.contains("mag_off")
         || var0.contains("magazine_off")
         || var0.contains("clipout")
         || var0.contains("clip_out")
         || var0.contains("mag_eject")
         || var0.contains("magazine_eject")
         || var0.contains("magrelease")
         || var0.contains("mag_release");
   }

   private static String ammoLabel(Object var0) {
      try {
         Class var1 = Class.forName("com.tacz.guns.api.item.IGun");
         Object var2 = invokeStatic(var1, new String[]{"getIGunOrNull"}, var0);
         if (var2 == null) {
            return null;
         }

         Object var3 = callAny(var2, new String[]{"useInventoryAmmo"}, var0);
         if (Boolean.TRUE.equals(var3)) {
            return null;
         }

         Object var4 = callAny(var2, new String[]{"getGunId"}, var0);
         if (var4 == null) {
            return null;
         }

         Class var5 = Class.forName("com.tacz.guns.api.TimelessAPI");
         Object var6 = invokeStatic(var5, new String[]{"getCommonGunIndex"}, var4);
         Object var7 = callAny(var6, new String[]{"orElse"}, null);
         if (var7 == null) {
            return null;
         }

         Object var8 = callAny(var7, new String[]{"getGunData"});
         if (var8 == null) {
            return null;
         }

         if (callAny(var8, new String[]{"getAmmoId"}) == null) {
            return null;
         }

         Object var9 = callAny(var8, new String[]{"getReloadData"});
         if (var9 != null && !Boolean.TRUE.equals(callAny(var9, new String[]{"isInfinite"}))) {
            Class var10 = Class.forName("com.tacz.guns.util.AttachmentDataUtils");
            Object var11 = invokeStatic(var10, new String[]{"getAmmoCountWithAttachment"}, var0, var8);
            Object var12 = callAny(var2, new String[]{"getCurrentAmmoCount"}, var0);
            if (var11 instanceof Number && var12 instanceof Number) {
               int var13 = ((Number)var11).intValue();
               int var14 = ((Number)var12).intValue();
               if (var13 < 1 || var13 > 4096 || var14 < 0 || var14 > var13) {
                  return null;
               } else if (var14 == 0) {
                  return "Empty";
               } else {
                  double var15 = (double)var14 / var13;
                  if (var15 < 0.3) {
                     return "Almost empty";
                  } else if (var15 <= 0.5) {
                     return "Half empty";
                  } else {
                     return var15 < 1.0 ? "Almost full" : "Full";
                  }
               }
            } else {
               return null;
            }
         } else {
            return null;
         }
      } catch (Throwable var17) {
         return null;
      }
   }

   private static int ammoColor(String var0) {
      if ("Empty".equals(var0)) {
         return -65536;
      } else if ("Almost empty".equals(var0)) {
         return -29696;
      } else {
         return "Half empty".equals(var0) ? -256 : -1;
      }
   }

   private static Object staticCall(String var0, String[] var1, Object... var2) {
      try {
         Class var3 = Class.forName(var0);
         return invokeStatic(var3, var1, var2);
      } catch (Throwable var4) {
         return null;
      }
   }

   private static boolean isTaczGun(Object var0) {
      try {
         Class var1 = Class.forName("com.tacz.guns.api.item.IGun");
         return invokeStatic(var1, new String[]{"getIGunOrNull"}, var0) != null;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isJammed(Object var0) {
      if (var0 == null) {
         return false;
      }

      try {
         Class var1 = Class.forName("vn.taczdof.limb.GunJamRev173");
         return Boolean.TRUE.equals(invokeStatic(var1, new String[]{"jammed"}, var0));
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isUnjamming() {
      try {
         Class var0 = Class.forName("vn.taczdof.limb.InspectGuard199");
         return Boolean.TRUE.equals(invokeStatic(var0, new String[]{"alreadyUnjamming"}));
      } catch (Throwable var1) {
         return false;
      }
   }

   private static Object currentRunner(Object var0, int var1) {
      if (var0 == null) {
         return null;
      }

      Object var2 = callAny(var0, new String[]{"getAnimation"}, var1);
      if (var2 != null && Boolean.TRUE.equals(callAny(var2, new String[]{"isTransitioning"}))) {
         Object var3 = callAny(var2, new String[]{"getTransitionTo"});
         if (var3 != null) {
            var2 = var3;
         }
      }

      return var2;
   }

   private static Object localPlayer() {
      Object var0 = minecraft();
      return fieldAny(var0, "player", "player");
   }

   private static Object minecraft() {
      try {
         Class var0 = Class.forName("net.minecraft.client.Minecraft");
         return invokeStatic(var0, new String[]{"getInstance", "getInstance"});
      } catch (Throwable var1) {
         return null;
      }
   }

   private static boolean isInspect(String var0) {
      return var0 != null && var0.contains("inspect");
   }

   private static boolean isUnjam(String var0) {
      return var0 != null && var0.contains("unjam");
   }

   private static boolean isExcluded(String var0) {
      return var0 != null && (var0.contains("retreat") || var0.contains("cancel"));
   }

   private static String lower(String var0) {
      return var0 == null ? "" : var0.toLowerCase(Locale.ROOT);
   }

   private static String stringValue(Object var0) {
      return var0 == null ? "" : String.valueOf(var0);
   }

   private static int number(Object var0, int var1) {
      return var0 instanceof Number ? ((Number)var0).intValue() : var1;
   }

   private static Object invokeStatic(Class<?> var0, String[] var1, Object... var2) throws Exception {
      return invokeMatching(var0, null, var1, var2, true);
   }

   private static Object callAny(Object var0, String[] var1, Object... var2) {
      if (var0 == null) {
         return null;
      }

      try {
         return invokeMatching(var0.getClass(), var0, var1, var2, false);
      } catch (Throwable var4) {
         return null;
      }
   }

   private static Object invokeMatching(Class<?> var0, Object var1, String[] var2, Object[] var3, boolean var4) throws Exception {
      for (String var8 : var2) {
         for (Method var12 : var0.getMethods()) {
            if (var12.getName().equals(var8) && compatible(var12.getParameterTypes(), var3) && var4 == Modifier.isStatic(var12.getModifiers())) {
               try {
                  return var12.invoke(var1, var3);
               } catch (IllegalArgumentException var15) {
               }
            }
         }

         for (Method var19 : var0.getDeclaredMethods()) {
            if (var19.getName().equals(var8) && compatible(var19.getParameterTypes(), var3) && var4 == Modifier.isStatic(var19.getModifiers())) {
               try {
                  var19.setAccessible(true);
                  return var19.invoke(var1, var3);
               } catch (IllegalArgumentException var14) {
               }
            }
         }
      }

      throw new NoSuchMethodException(var0.getName());
   }

   private static boolean compatible(Class<?>[] var0, Object[] var1) {
      if (var0.length != var1.length) {
         return false;
      }

      for (int var2 = 0; var2 < var0.length; var2++) {
         if (var1[var2] == null) {
            if (var0[var2].isPrimitive()) {
               return false;
            }
         } else {
            Class var3 = var0[var2];
            if (var3.isPrimitive()) {
               var3 = wrap(var3);
            }

            if (!var3.isAssignableFrom(var1[var2].getClass())) {
               return false;
            }
         }
      }

      return true;
   }

   private static Class<?> wrap(Class<?> var0) {
      if (var0 == int.class) {
         return Integer.class;
      } else if (var0 == long.class) {
         return Long.class;
      } else if (var0 == boolean.class) {
         return Boolean.class;
      } else if (var0 == float.class) {
         return Float.class;
      } else if (var0 == double.class) {
         return Double.class;
      } else if (var0 == short.class) {
         return Short.class;
      } else if (var0 == byte.class) {
         return Byte.class;
      } else {
         return var0 == char.class ? Character.class : var0;
      }
   }

   private static Object fieldAny(Object var0, String... var1) {
      if (var0 == null) {
         return null;
      }

      for (String var5 : var1) {
         for (Class var6 = var0.getClass(); var6 != null; var6 = var6.getSuperclass()) {
            try {
               Field var7 = var6.getDeclaredField(var5);
               var7.setAccessible(true);
               return var7.get(var0);
            } catch (Throwable var8) {
            }
         }
      }

      return null;
   }

   private static Object fieldOfType(Object var0, String var1) {
      if (var0 == null) {
         return null;
      }

      try {
         Class var2 = Class.forName(var1);

         for (Class var3 = var0.getClass(); var3 != null; var3 = var3.getSuperclass()) {
            for (Field var7 : var3.getDeclaredFields()) {
               if (var2.isAssignableFrom(var7.getType())) {
                  try {
                     var7.setAccessible(true);
                     Object var8 = var7.get(var0);
                     if (var8 != null) {
                        return var8;
                     }
                  } catch (Throwable var9) {
                  }
               }
            }
         }
      } catch (Throwable var10) {
      }

      return null;
   }

   private static int fontWidth(Object var0, String var1) {
      for (Method var5 : var0.getClass().getMethods()) {
         Class[] var6 = var5.getParameterTypes();
         if (var6.length == 1 && var6[0] == String.class && (var5.getReturnType() == int.class || var5.getReturnType() == Integer.class)) {
            try {
               return ((Number)var5.invoke(var0, var1)).intValue();
            } catch (Throwable var8) {
            }
         }
      }

      return -1;
   }

   private static void invokeGuiText(Object var0, Object var1, String var2, int var3, int var4, int var5) {
      for (Method var9 : var0.getClass().getMethods()) {
         Class[] var10 = var9.getParameterTypes();
         if (var10.length == 6
            && var10[0].isInstance(var1)
            && var10[1] == String.class
            && var10[2] == int.class
            && var10[3] == int.class
            && var10[4] == int.class
            && var10[5] == boolean.class) {
            try {
               var9.invoke(var0, var1, var2, var3, var4, var5, true);
               return;
            } catch (Throwable var13) {
            }
         }

         if (var10.length == 5
            && var10[0].isInstance(var1)
            && var10[1] == String.class
            && var10[2] == int.class
            && var10[3] == int.class
            && var10[4] == int.class) {
            try {
               var9.invoke(var0, var1, var2, var3, var4, var5);
               return;
            } catch (Throwable var12) {
            }
         }
      }
   }

   private static void invokeGuiFill(Object var0, int var1, int var2, int var3, int var4, int var5) {
      for (Method var9 : var0.getClass().getMethods()) {
         Class[] var10 = var9.getParameterTypes();
         if (var10.length == 5
            && var10[0] == int.class
            && var10[1] == int.class
            && var10[2] == int.class
            && var10[3] == int.class
            && var10[4] == int.class
            && var9.getReturnType() == void.class) {
            try {
               var9.invoke(var0, var1, var2, var3, var4, var5);
               return;
            } catch (Throwable var12) {
            }
         }
      }
   }

   private static void clearPending() {
      pendingOwner = null;
      pendingStack = null;
      pendingController = null;
      pendingRunner = null;
      pendingTrack = -1;
      triggerNanos = 0L;
   }
}
