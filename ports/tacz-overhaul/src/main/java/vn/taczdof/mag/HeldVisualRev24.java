package vn.taczdof.mag;

import java.util.Locale;
import vn.taczdof.VisualRev36;

public final class HeldVisualRev24 {
   private static final StackWalker WALK = StackWalker.getInstance();

   public static boolean punchy() {
      try {
         return WALK.walk(var0 -> var0.filter(var0x -> {
            String var1x = var0x.getClassName().toLowerCase(Locale.ROOT);
            return var1x.contains("punchy") || var1x.equals("net.minecraft.client.renderer.iteminhandrenderer");
         }).findFirst().map(var0x -> var0x.getClassName().toLowerCase(Locale.ROOT).contains("punchy")).orElse(false));
      } catch (RuntimeException | LinkageError var1) {
         return false;
      }
   }

   static String ammo(MagData var0) {
      return String.valueOf(var0.ammo()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9:]", "");
   }

   static boolean rifle762(MagData var0) {
      String var1 = ammo(var0);
      return var1.matches(".*:(?:762x39(?:mm)?|762x51(?:mm)?|762x54r?(?:mm)?|308(?:win)?)");
   }

   public static float gui(float var0, MagData var1) {
      return TimingHudRev187.gui(VisualRev36.gui(var0, var1.capacity(), var1.isClip()), ammo(var1));
   }

   public static float size(float var0, MagData var1, boolean var2) {
      if (var1.isClip()) {
         return var2 ? 0.58F : 0.3F;
      } else {
         return rifle762(var1) && var1.capacity() >= 15 ? Math.max(var0, var2 ? 0.66F : 0.38F) : var0;
      }
   }

   public static float mesh(float var0, Object var1, MagData var2, float var3) {
      String var4 = String.valueOf(var1);
      if (!var4.contains("PERSON")) {
         return var0;
      }

      boolean var5 = var4.startsWith("FIRST_PERSON");
      return Float.isFinite(var3) && !(var3 < 1.0E-4F) ? size(var0 * var3, var2, var5) / var3 : var0;
   }

   public static boolean first(Object var0) {
      return String.valueOf(var0).startsWith("FIRST_PERSON");
   }

   public static boolean left(Object var0) {
      return String.valueOf(var0).contains("LEFT");
   }

   public static double[] anchor(MagData var0, boolean var1, boolean var2, boolean var3) {
      if (!var1) {
         return null;
      } else if (!var3) {
         return new double[]{0.0, 0.0, 0.0};
      } else if (var0.isClip()) {
         return new double[]{0.0, 0.32, -0.02};
      } else {
         return rifle762(var0) && var0.capacity() >= 15 ? new double[]{0.0, 0.04, -0.02} : null;
      }
   }
}
