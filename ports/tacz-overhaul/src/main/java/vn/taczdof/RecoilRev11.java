package vn.taczdof;

public final class RecoilRev11 {
   private static boolean pitchLogged;
   private static boolean yawLogged;

   private RecoilRev11() {
   }

   public static float pitch(float var0) {
      if (!ExtrasRev104.strongerRecoil()) {
         return var0;
      }

      float var1 = var0 * 4.0F;
      if (!Float.isFinite(var1)) {
         return var0;
      }

      if (!pitchLogged) {
         pitchLogged = true;
         System.out.println("[TaCZ Overhaul] Stronger recoil pitch: " + var0 + " -> " + var1);
      }

      return var1;
   }

   public static float yaw(float var0) {
      if (!ExtrasRev104.strongerRecoil()) {
         return var0;
      }

      float var1 = var0 * 3.0F;
      if (!Float.isFinite(var1)) {
         return var0;
      }

      if (!yawLogged) {
         yawLogged = true;
         System.out.println("[TaCZ Overhaul] Stronger recoil yaw: " + var0 + " -> " + var1);
      }

      return var1;
   }
}
