package vn.taczdof;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

public final class AdsMovementRev50 {
   private static double phase;
   private static double gait;
   private static double speed;
   private static double vxSmooth;
   private static double vzSmooth;
   private static double side;
   private static double forward;
   private static double yaw;
   private static double pitch;

   private AdsMovementRev50() {
   }

   public static void reset() {
      pitch = 0.0;
      yaw = 0.0;
      forward = 0.0;
      side = 0.0;
      vzSmooth = 0.0;
      vxSmooth = 0.0;
      speed = 0.0;
      gait = 0.0;
      phase = 0.0;
   }

   private static double clamp(double var0, double var2, double var4) {
      return Math.max(var2, Math.min(var4, var0));
   }

   private static double smooth(double var0, double var2, double var4, double var6) {
      return var0 + (var2 - var0) * -Math.expm1(-var4 * var6);
   }

   public static void sample(LocalPlayer var0, float var1, float var2, float var3) {
      Vec3 var4 = var0.getDeltaMovement();
      step(var4.x, var4.z, var1, var2, var3);
   }

   static void step(double var0, double var2, float var4, float var5, float var6) {
      if (Double.isFinite(var0) && Double.isFinite(var2) && Float.isFinite(var4) && Float.isFinite(var5) && Float.isFinite(var6) && !(var6 < 0.0F)) {
         double var7 = Math.min(var6, 0.075);
         double var9 = clamp(var4, 0.0, 1.0);
         var9 = var9 * var9 * (3.0 - 2.0 * var9);
         vxSmooth = smooth(vxSmooth, clamp(var0, -0.35, 0.35), var7, 9.0);
         vzSmooth = smooth(vzSmooth, clamp(var2, -0.35, 0.35), var7, 9.0);
         double var11 = Math.hypot(vxSmooth, vzSmooth);
         double var13 = clamp((var11 - 0.012) / 0.115, 0.0, 1.0);
         gait = smooth(gait, var13, var7, 5.0);
         speed = smooth(speed, clamp((var11 - 0.012) / 0.075, 0.0, 1.0) * var9, var7, 6.0);
         double var15 = Math.toRadians(var5);
         double var17 = clamp((vxSmooth * Math.cos(var15) + vzSmooth * Math.sin(var15)) / 0.095, -1.0, 1.0) * var9;
         double var19 = clamp((-vxSmooth * Math.sin(var15) + vzSmooth * Math.cos(var15)) / 0.095, -1.0, 1.0) * var9;
         side = smooth(side, var17, var7, 5.0);
         forward = smooth(forward, var19, var7, 5.0);
         phase = (phase + var7 * (0.62 + 0.48 * gait) * Math.PI * 2.0 * gait) % (Math.PI * 2);
         double var21 = 0.95 * speed * Math.sin(phase) + 0.38 * side;
         double var23 = 0.14 * speed * Math.cos(phase * 2.0 - 0.3) + 0.045 * forward;
         yaw = smooth(yaw, var21, var7, 9.0);
         pitch = smooth(pitch, var23, var7, 8.0);
         if (var9 == 0.0 && speed < 1.0E-4 && Math.abs(yaw) + Math.abs(pitch) < 1.0E-4) {
            speed = 0.0;
            forward = 0.0;
            side = 0.0;
            pitch = 0.0;
            yaw = 0.0;
         }
      } else {
         reset();
      }
   }

   public static float yaw() {
      return (float)yaw;
   }

   public static float pitch() {
      return (float)pitch;
   }
}
